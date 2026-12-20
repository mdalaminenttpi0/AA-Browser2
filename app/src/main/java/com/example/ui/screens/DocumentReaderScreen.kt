package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.browser.DocumentKind
import com.example.browser.DocumentReaderState
import com.example.browser.ParsedDocument
import java.io.File

private val DOC_PICKER_MIMES = arrayOf(
    "application/pdf",
    "application/msword",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.ms-excel",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "text/csv",
    "text/comma-separated-values",
    "application/vnd.ms-powerpoint",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "text/html",
    "application/xhtml+xml"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentReaderScreen(
    state: DocumentReaderState,
    onOpenDocumentUri: (Uri, String?) -> Unit,
    onMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val docPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onOpenDocumentUri(uri, context.contentResolver.getType(uri))
        }
    }

    val docSearchKey = when (state) {
        is DocumentReaderState.Ready -> "${state.sourceUri}|${state.document.title}"
        else -> ""
    }
    var searchVisible by remember(docSearchKey) { mutableStateOf(false) }
    var searchQuery by remember(docSearchKey) { mutableStateOf("") }

    BackHandler(enabled = searchVisible && state is DocumentReaderState.Ready) {
        searchVisible = false
        searchQuery = ""
    }

    val titleText = when (state) {
        is DocumentReaderState.Idle -> "Document Reader"
        is DocumentReaderState.Loading -> state.title
        is DocumentReaderState.Ready -> state.document.title
        is DocumentReaderState.Error -> state.title
    }

    val kind = when (state) {
        is DocumentReaderState.Ready -> state.document.kind
        else -> DocumentKind.UNKNOWN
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
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("doc_reader_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (state is DocumentReaderState.Ready) {
                            val badgeColor = when (kind) {
                                DocumentKind.PDF -> Color(0xFFDC2626)
                                DocumentKind.WORD -> Color(0xFF2563EB)
                                DocumentKind.EXCEL -> Color(0xFF16A34A)
                                DocumentKind.POWERPOINT -> Color(0xFFEA580C)
                                DocumentKind.UNKNOWN -> MaterialTheme.colorScheme.primary
                            }
                            Surface(
                                color = badgeColor.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = kind.badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = badgeColor,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = titleText,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (state is DocumentReaderState.Ready) {
                        IconButton(
                            onClick = {
                                if (searchVisible) {
                                    searchVisible = false
                                    searchQuery = ""
                                } else {
                                    searchVisible = true
                                }
                            },
                            modifier = Modifier.testTag("doc_reader_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Search in preview",
                                tint = if (searchVisible) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                    IconButton(
                        onClick = { docPickerLauncher.launch(DOC_PICKER_MIMES) },
                        modifier = Modifier.testTag("doc_reader_open_picker_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = "Open document file"
                        )
                    }
                    if (state is DocumentReaderState.Ready) {
                        IconButton(
                            onClick = {
                                openExternalDocument(context, state.sourceUri, state.mimeType, onMessage)
                            },
                            modifier = Modifier.testTag("doc_reader_open_external_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = "Open in another app"
                            )
                        }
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
            when (state) {
                is DocumentReaderState.Idle -> {
                    EmptyDocumentReaderPlaceholder(
                        onPickFile = { docPickerLauncher.launch(DOC_PICKER_MIMES) }
                    )
                }
                is DocumentReaderState.Loading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = "Opening ${state.title}...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                is DocumentReaderState.Error -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "Could not open document",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { docPickerLauncher.launch(DOC_PICKER_MIMES) }) {
                                Text("Choose Another")
                            }
                            if (state.sourceUri != null) {
                                FilledTonalButton(
                                    onClick = {
                                        openExternalDocument(
                                            context,
                                            state.sourceUri,
                                            state.mimeType ?: "*/*",
                                            onMessage
                                        )
                                    }
                                ) {
                                    Text("Open Externally")
                                }
                            }
                        }
                    }
                }
                is DocumentReaderState.Ready -> {
                    val onCloseSearch = {
                        searchVisible = false
                        searchQuery = ""
                    }
                    when (val doc = state.document) {
                        is ParsedDocument.PdfDocument -> PdfViewerBody(
                            doc = doc,
                            searchVisible = searchVisible,
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            onCloseSearch = onCloseSearch
                        )
                        is ParsedDocument.WordDocument -> WordViewerBody(
                            doc = doc,
                            searchVisible = searchVisible,
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            onCloseSearch = onCloseSearch
                        )
                        is ParsedDocument.ExcelDocument -> ExcelViewerBody(
                            doc = doc,
                            context = context,
                            onMessage = onMessage,
                            searchVisible = searchVisible,
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            onCloseSearch = onCloseSearch
                        )
                        is ParsedDocument.PowerPointDocument -> PowerPointViewerBody(
                            doc = doc,
                            searchVisible = searchVisible,
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            onCloseSearch = onCloseSearch
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyDocumentReaderPlaceholder(onPickFile: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, tint = Color(0xFFDC2626), modifier = Modifier.size(34.dp))
            Icon(Icons.Rounded.Description, contentDescription = null, tint = Color(0xFF2563EB), modifier = Modifier.size(34.dp))
            Icon(Icons.Rounded.GridOn, contentDescription = null, tint = Color(0xFF16A34A), modifier = Modifier.size(34.dp))
            Icon(Icons.Rounded.Slideshow, contentDescription = null, tint = Color(0xFFEA580C), modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Built-in Document Reader",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Read PDF, Word (.docx/.doc), Excel (.xlsx/.csv/.xls), and PowerPoint (.pptx/.ppt) files directly inside AA browse.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        FilledTonalButton(
            onClick = onPickFile,
            modifier = Modifier.testTag("empty_doc_picker_button")
        ) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("  Choose Document")
        }
    }
}

private fun openExternalDocument(
    context: Context,
    uri: Uri,
    mimeType: String,
    onMessage: (String) -> Unit
) {
    val shareUri = if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
        runCatching {
            androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                File(uri.path!!)
            )
        }.getOrDefault(uri)
    } else uri

    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(shareUri, mimeType.ifBlank { "*/*" })
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "Open document with"))
    }.onFailure {
        onMessage("No external app found to open this file")
    }
}
