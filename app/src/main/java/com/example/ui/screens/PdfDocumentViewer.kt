package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.browser.ParsedDocument
import com.example.browser.ZoomTransformState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun PdfViewerBody(
    doc: ParsedDocument.PdfDocument,
    searchVisible: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit
) {
    var zoomState by remember(doc.filePath) { mutableStateOf(ZoomTransformState()) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var settledRenderZoom by remember(doc.filePath) { mutableFloatStateOf(1.0f) }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val renderMutex = remember(doc.filePath) { Mutex() }

    LaunchedEffect(zoomState.scale) {
        delay(180L)
        settledRenderZoom = when {
            zoomState.scale >= 2.2f -> 2.5f
            zoomState.scale >= 1.4f -> 1.75f
            else -> 1.0f
        }
    }

    val rendererHolder = remember(doc.filePath) {
        runCatching {
            val file = File(doc.filePath)
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            pfd to renderer
        }.getOrNull()
    }

    DisposableEffect(rendererHolder) {
        onDispose {
            runCatching { rendererHolder?.second?.close() }
            runCatching { rendererHolder?.first?.close() }
        }
    }

    if (rendererHolder == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Failed to open PDF file.", color = MaterialTheme.colorScheme.error)
        }
        return
    }

    val renderer = rendererHolder.second
    val totalPages = renderer.pageCount
    val parsedPage = searchQuery.trim().toIntOrNull()

    LaunchedEffect(parsedPage, totalPages) {
        if (parsedPage != null && parsedPage in 1..totalPages) {
            listState.animateScrollToItem(parsedPage - 1)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val firstVisible = (listState.firstVisibleItemIndex + 1).coerceIn(1, totalPages.coerceAtLeast(1))
                Text(
                    text = "Page $firstVisible / $totalPages",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                DocumentZoomControls(
                    zoomState = zoomState,
                    viewportSize = viewportSize,
                    onZoomStateChange = { zoomState = it },
                    tagPrefix = "pdf"
                )
            }
        }

        val currentPage = (listState.firstVisibleItemIndex + 1).coerceIn(1, totalPages.coerceAtLeast(1))
        DocumentSearchBar(
            visible = searchVisible,
            query = searchQuery,
            placeholder = if (totalPages > 0) "Jump to page (1–$totalPages)..." else "No pages",
            statusText = when {
                searchQuery.isBlank() -> "PDF rendered as pages — enter a page number (1–$totalPages)"
                parsedPage != null && parsedPage in 1..totalPages -> "Jumped to Page $parsedPage of $totalPages"
                else -> "Enter a valid page between 1 and $totalPages"
            },
            hasNavigation = totalPages > 1,
            canNavigate = totalPages > 1,
            keyboardType = KeyboardType.Number,
            onQueryChange = { raw ->
                val digitsOnly = raw.filter { it.isDigit() }
                onSearchQueryChange(digitsOnly)
            },
            onPrev = {
                val target = (currentPage - 1).coerceAtLeast(1)
                coroutineScope.launch { listState.animateScrollToItem(target - 1) }
            },
            onNext = {
                val target = (currentPage + 1).coerceAtMost(totalPages.coerceAtLeast(1))
                coroutineScope.launch { listState.animateScrollToItem(target - 1) }
            },
            onClose = onCloseSearch
        )

        DocumentZoomViewport(
            zoomState = zoomState,
            onZoomStateChange = { zoomState = it },
            onViewportSizeChanged = { viewportSize = it },
            verticalScrollableState = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val density = LocalDensity.current
                val baseWidthPx = with(density) { (maxWidth - 24.dp).toPx().toInt().coerceAtLeast(360) }
                val targetRenderWidth = (baseWidthPx * settledRenderZoom).toInt().coerceIn(360, 2560)
                val pageWidthDp = maxWidth - 24.dp

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    items(totalPages, key = { it }) { pageIdx ->
                        val bitmap by produceState<Bitmap?>(initialValue = null, doc.filePath, pageIdx, targetRenderWidth) {
                            value = withContext(Dispatchers.Default) {
                                renderMutex.withLock {
                                    runCatching {
                                        renderer.openPage(pageIdx).use { page ->
                                            val ratio = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                                            val outW = targetRenderWidth
                                            val outH = (outW * ratio).toInt().coerceAtLeast(1)
                                            val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                                            bmp.eraseColor(AndroidColor.WHITE)
                                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                            bmp
                                        }
                                    }.getOrNull()
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            shadowElevation = 2.dp,
                            color = Color.White,
                            modifier = Modifier.width(pageWidthDp)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                val rendered = bitmap
                                if (rendered != null) {
                                    Image(
                                        bitmap = rendered.asImageBitmap(),
                                        contentDescription = "PDF page ${pageIdx + 1}",
                                        contentScale = ContentScale.FillWidth,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(340.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                    }
                                }
                                Text(
                                    text = "Page ${pageIdx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF64748B),
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
