package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.browser.BijoyUnicodeConverter
import com.example.browser.DocumentSearchHelper
import com.example.browser.ExcelSheet
import com.example.browser.ParsedDocument
import com.example.browser.ZoomTransformState

@Composable
internal fun ExcelViewerBody(
    doc: ParsedDocument.ExcelDocument,
    context: Context,
    onMessage: (String) -> Unit,
    searchVisible: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit
) {
    var selectedSheetIdx by remember(doc.title) { mutableIntStateOf(0) }
    var inspectedCell by remember { mutableStateOf<Pair<String, String>?>(null) }
    var currentMatchIdx by remember(doc.title) { mutableIntStateOf(0) }
    var forceBijoy by remember(doc.title) { mutableStateOf(false) }
    var zoomState by remember(doc.title) { mutableStateOf(ZoomTransformState()) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    val effectiveSheets = remember(doc.sheets, forceBijoy) {
        if (!forceBijoy) doc.sheets else convertExcelSheetsToBijoy(doc.sheets)
    }

    val verticalListState = rememberLazyListState()
    val horizontalScroll = rememberScrollState()
    val density = LocalDensity.current

    val matches = remember(effectiveSheets, searchQuery) {
        DocumentSearchHelper.findExcelMatches(effectiveSheets, searchQuery)
    }

    LaunchedEffect(matches) {
        currentMatchIdx = 0
    }

    val safeMatchIdx = if (matches.isEmpty()) 0 else currentMatchIdx.coerceIn(0, matches.lastIndex)
    val focusedMatch = matches.getOrNull(safeMatchIdx)

    LaunchedEffect(focusedMatch) {
        if (focusedMatch != null) {
            if (selectedSheetIdx != focusedMatch.sheetIndex) {
                selectedSheetIdx = focusedMatch.sheetIndex
                zoomState = zoomState.copy(offsetX = 0f, offsetY = 0f)
            }
            verticalListState.animateScrollToItem(focusedMatch.rowIndex)
            val targetX = with(density) { (focusedMatch.colIndex * 128.dp.toPx() - 48.dp.toPx()).toInt().coerceAtLeast(0) }
            horizontalScroll.animateScrollTo(targetX)
        }
    }

    val activeSheet = effectiveSheets.getOrNull(selectedSheetIdx) ?: effectiveSheets.firstOrNull()

    Column(modifier = Modifier.fillMaxSize()) {
        doc.note?.let { note ->
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    val sheetCountLabel = if (effectiveSheets.size > 1) {
                        "Sheet ${selectedSheetIdx + 1}/${effectiveSheets.size} • "
                    } else ""
                    Text(
                        text = "$sheetCountLabel${activeSheet?.rows?.size ?: 0} rows",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    FilterChip(
                        selected = forceBijoy,
                        onClick = { forceBijoy = !forceBijoy },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("excel_bijoy_chip"),
                        label = { Text("Bijoy", style = MaterialTheme.typography.labelSmall) }
                    )
                }
                DocumentZoomControls(
                    zoomState = zoomState,
                    viewportSize = viewportSize,
                    onZoomStateChange = { zoomState = it },
                    tagPrefix = "excel"
                )
            }
        }

        DocumentSearchBar(
            visible = searchVisible,
            query = searchQuery,
            placeholder = "Search cells across sheets...",
            statusText = when {
                searchQuery.isBlank() -> "Type to search all cells & sheets"
                matches.isEmpty() -> "No matching cells found"
                else -> {
                    val hit = focusedMatch!!
                    val hitSheet = effectiveSheets.getOrNull(hit.sheetIndex)?.name ?: "Sheet ${hit.sheetIndex + 1}"
                    "Match ${safeMatchIdx + 1} / ${matches.size} • $hitSheet ${hit.cellRef}"
                }
            },
            hasNavigation = true,
            canNavigate = matches.isNotEmpty(),
            onQueryChange = onSearchQueryChange,
            onPrev = {
                if (matches.isNotEmpty()) {
                    currentMatchIdx = if (safeMatchIdx - 1 < 0) matches.lastIndex else safeMatchIdx - 1
                }
            },
            onNext = {
                if (matches.isNotEmpty()) {
                    currentMatchIdx = (safeMatchIdx + 1) % matches.size
                }
            },
            onClose = onCloseSearch
        )

        if (effectiveSheets.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(effectiveSheets) { idx, sheet ->
                    val sheetMatchCount = if (searchQuery.isBlank()) 0 else matches.count { it.sheetIndex == idx }
                    FilterChip(
                        selected = idx == selectedSheetIdx,
                        onClick = {
                            selectedSheetIdx = idx
                            zoomState = zoomState.copy(offsetX = 0f, offsetY = 0f)
                        },
                        label = {
                            Text(
                                if (sheetMatchCount > 0) "${sheet.name} ($sheetMatchCount)" else sheet.name
                            )
                        }
                    )
                }
            }
            HorizontalDivider()
        }

        if (activeSheet == null || activeSheet.rows.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "This worksheet is empty.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            val colCount = activeSheet.rows.maxOfOrNull { it.size } ?: 0

            DocumentZoomViewport(
                zoomState = zoomState,
                onZoomStateChange = { zoomState = it },
                onViewportSizeChanged = { viewportSize = it },
                verticalScrollableState = verticalListState,
                horizontalScrollableState = horizontalScroll,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .horizontalScroll(horizontalScroll)
                ) {
                    Row(
                        modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(48.dp)
                                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "#",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        for (col in 0 until colCount) {
                            Box(
                                modifier = Modifier
                                    .width(128.dp)
                                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = DocumentSearchHelper.indexToExcelColName(col),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    LazyColumn(
                        state = verticalListState,
                        modifier = Modifier.weight(1f)
                    ) {
                        itemsIndexed(activeSheet.rows) { rowIdx, row ->
                            val isHeader = rowIdx == 0
                            Row(
                                modifier = Modifier.background(
                                    when {
                                        isHeader -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                        rowIdx % 2 == 0 -> MaterialTheme.colorScheme.surface
                                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
                                    }
                                )
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(48.dp)
                                        .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${rowIdx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                for (col in 0 until colCount) {
                                    val cellVal = row.getOrElse(col) { "" }
                                    val cellRef = "${DocumentSearchHelper.indexToExcelColName(col)}${rowIdx + 1}"
                                    val hasMatch = searchQuery.isNotBlank() && cellVal.contains(searchQuery.trim(), ignoreCase = true)
                                    val isFocusedCell = focusedMatch != null &&
                                        focusedMatch.sheetIndex == selectedSheetIdx &&
                                        focusedMatch.rowIndex == rowIdx &&
                                        focusedMatch.colIndex == col
                                    val cellBg = when {
                                        isFocusedCell -> Color(0xFFFED7AA).copy(alpha = 0.55f)
                                        hasMatch -> Color(0xFFFEF08A).copy(alpha = 0.35f)
                                        else -> Color.Transparent
                                    }
                                    val borderWidth = if (isFocusedCell) 2.dp else 0.5.dp
                                    val borderColor = if (isFocusedCell) {
                                        Color(0xFFEA580C)
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .width(128.dp)
                                            .background(cellBg)
                                            .border(borderWidth, borderColor)
                                            .clickable(enabled = cellVal.isNotEmpty()) {
                                                inspectedCell = cellRef to cellVal
                                            }
                                            .padding(horizontal = 8.dp, vertical = 10.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Text(
                                            text = remember(cellVal, searchQuery, isFocusedCell) {
                                                buildHighlightedString(cellVal, searchQuery.trim(), focused = isFocusedCell)
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            fontFamily = resolveDocumentFontFamily(cellVal),
                                            fontWeight = if (isHeader || isFocusedCell) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    inspectedCell?.let { (ref, text) ->
        AlertDialog(
            onDismissRequest = { inspectedCell = null },
            title = { Text("Cell $ref") },
            text = {
                SelectionContainer {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = resolveDocumentFontFamily(text)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("Cell $ref", text))
                        onMessage("Copied cell $ref")
                        inspectedCell = null
                    }
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("  Copy")
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectedCell = null }) { Text("Close") }
            }
        )
    }
}

private fun convertExcelSheetsToBijoy(sheets: List<ExcelSheet>): List<ExcelSheet> = sheets.map { sheet ->
    sheet.copy(
        rows = sheet.rows.map { row ->
            row.map { cell ->
                if (cell.isBlank()) cell else BijoyUnicodeConverter.convertToUnicode(cell)
            }
        }
    )
}
