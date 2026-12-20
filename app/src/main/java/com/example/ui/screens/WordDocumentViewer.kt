package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.browser.BijoyUnicodeConverter
import com.example.browser.DocumentSearchHelper
import com.example.browser.ParsedDocument
import com.example.browser.WordBlock
import com.example.browser.ZoomTransformState

@Composable
internal fun WordViewerBody(
    doc: ParsedDocument.WordDocument,
    searchVisible: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit
) {
    var zoomState by remember(doc.title) { mutableStateOf(ZoomTransformState()) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var filterMatchesOnly by remember(doc.title) { mutableStateOf(false) }
    var paperMode by remember(doc.title) { mutableStateOf(true) }
    var forceBijoy by remember(doc.title) { mutableStateOf(false) }
    var currentMatchIdx by remember(doc.title) { mutableIntStateOf(0) }
    val listState = rememberLazyListState()

    val effectiveBlocks = remember(doc.blocks, forceBijoy) {
        if (!forceBijoy) doc.blocks else convertWordBlocksToBijoy(doc.blocks)
    }

    val textScale = 1.0f
    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val wordMatches = remember(effectiveBlocks, searchQuery) {
        DocumentSearchHelper.findWordMatches(effectiveBlocks, searchQuery)
    }
    val totalOccurrences = remember(wordMatches) {
        wordMatches.sumOf { it.matchCount }
    }

    LaunchedEffect(wordMatches) {
        currentMatchIdx = 0
    }

    val safeMatchIdx = if (wordMatches.isEmpty()) 0 else currentMatchIdx.coerceIn(0, wordMatches.lastIndex)
    val focusedBlockIndex = wordMatches.getOrNull(safeMatchIdx)?.blockIndex

    val displayedBlocks = remember(effectiveBlocks, wordMatches, searchQuery, filterMatchesOnly) {
        if (searchQuery.isBlank() || !filterMatchesOnly) {
            effectiveBlocks.mapIndexed { idx, block -> idx to block }
        } else {
            val matchingBlockIndices = wordMatches.map { it.blockIndex }.toHashSet()
            effectiveBlocks.mapIndexedNotNull { idx, block ->
                if (matchingBlockIndices.contains(idx)) idx to block else null
            }
        }
    }

    LaunchedEffect(focusedBlockIndex, filterMatchesOnly, displayedBlocks) {
        if (focusedBlockIndex != null) {
            val posInDisplayed = displayedBlocks.indexOfFirst { it.first == focusedBlockIndex }
            if (posInDisplayed >= 0) {
                listState.animateScrollToItem(posInDisplayed + 1)
            }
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                ) {
                    FilterChip(
                        selected = paperMode,
                        onClick = { paperMode = !paperMode },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("word_paper_mode_chip"),
                        label = {
                            Text(
                                text = if (paperMode) "Paper" else "Theme",
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Article,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                    FilterChip(
                        selected = forceBijoy,
                        onClick = { forceBijoy = !forceBijoy },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("word_bijoy_chip"),
                        label = {
                            Text(
                                text = "Bijoy",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    )
                    Text(
                        text = if (searchQuery.isBlank()) "${effectiveBlocks.size} blocks"
                        else "$totalOccurrences matches",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DocumentZoomControls(
                    zoomState = zoomState,
                    viewportSize = viewportSize,
                    onZoomStateChange = { zoomState = it },
                    tagPrefix = "word"
                )
            }
        }

        DocumentSearchBar(
            visible = searchVisible,
            query = searchQuery,
            placeholder = "Search inside Word document...",
            statusText = when {
                searchQuery.isBlank() -> "Type to search paragraphs & tables"
                wordMatches.isEmpty() -> "No matches found"
                else -> "Match ${safeMatchIdx + 1} / ${wordMatches.size} sections ($totalOccurrences hits)"
            },
            hasNavigation = true,
            canNavigate = wordMatches.isNotEmpty(),
            onQueryChange = onSearchQueryChange,
            onPrev = {
                if (wordMatches.isNotEmpty()) {
                    currentMatchIdx = if (safeMatchIdx - 1 < 0) wordMatches.lastIndex else safeMatchIdx - 1
                }
            },
            onNext = {
                if (wordMatches.isNotEmpty()) {
                    currentMatchIdx = (safeMatchIdx + 1) % wordMatches.size
                }
            },
            onClose = onCloseSearch,
            trailingExtra = {
                FilterChip(
                    selected = filterMatchesOnly,
                    onClick = { filterMatchesOnly = !filterMatchesOnly },
                    label = {
                        Text(
                            text = "Filter",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                )
            }
        )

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

        val canvasBackdrop = if (paperMode) {
            if (isDarkTheme) Color(0xFF1A1D24) else Color(0xFFE9EDF3)
        } else {
            MaterialTheme.colorScheme.background
        }
        val pageSurfaceColor = if (paperMode) Color.White else MaterialTheme.colorScheme.surface
        val pageBorderColor = if (paperMode) Color(0xFFCBD5E1) else MaterialTheme.colorScheme.outlineVariant
        val defaultTextColor = if (paperMode) Color(0xFF111827) else MaterialTheme.colorScheme.onSurface
        val subtleBorderColor = if (paperMode) Color(0xFFCBD5E1) else MaterialTheme.colorScheme.outlineVariant
        val adaptDarkColors = !paperMode && isDarkTheme

        DocumentZoomViewport(
            zoomState = zoomState,
            onZoomStateChange = { zoomState = it },
            onViewportSizeChanged = { viewportSize = it },
            verticalScrollableState = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(canvasBackdrop)
        ) {
            SelectionContainer {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 820.dp)
                        .align(Alignment.TopCenter),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
                ) {
                    item(key = "word_page_top") {
                        Surface(
                            color = pageSurfaceColor,
                            shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp),
                            border = BorderStroke(1.dp, pageBorderColor.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Spacer(modifier = Modifier.height(18.dp))
                        }
                    }

                    itemsIndexed(
                        items = displayedBlocks,
                        key = { _, (origIdx, _) -> "word_block_$origIdx" }
                    ) { _, (origIdx, block) ->
                        val isFocusedMatch = searchQuery.isNotBlank() && origIdx == focusedBlockIndex
                        Surface(
                            color = if (isFocusedMatch) {
                                if (paperMode) Color(0xFFFFFBEB) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.18f)
                            } else {
                                pageSurfaceColor
                            },
                            border = BorderStroke(
                                width = if (isFocusedMatch) 1.5.dp else 0.5.dp,
                                color = if (isFocusedMatch) {
                                    Color(0xFFF59E0B)
                                } else {
                                    pageBorderColor.copy(alpha = 0.2f)
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 2.dp)
                            ) {
                                when (block) {
                                    is WordBlock.RichParagraph -> {
                                        RichParagraphBlockView(
                                            block = block,
                                            textScale = textScale,
                                            defaultTextColor = defaultTextColor,
                                            subtleBorderColor = subtleBorderColor,
                                            adaptDarkColors = adaptDarkColors,
                                            searchQuery = searchQuery
                                        )
                                    }
                                    is WordBlock.Table -> {
                                        WordRichTableCard(
                                            table = block,
                                            textScale = textScale,
                                            defaultTextColor = defaultTextColor,
                                            subtleBorderColor = subtleBorderColor,
                                            paperMode = paperMode,
                                            adaptDarkColors = adaptDarkColors,
                                            searchQuery = searchQuery
                                        )
                                    }
                                    is WordBlock.ImageBlock -> {
                                        WordEmbeddedImageView(block = block)
                                    }
                                    is WordBlock.PageBreak -> {
                                        WordPageBreakDivider(
                                            pageNumber = block.pageNumber,
                                            borderColor = subtleBorderColor
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "word_page_bottom") {
                        Surface(
                            color = pageSurfaceColor,
                            shape = RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp),
                            border = BorderStroke(1.dp, pageBorderColor.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Spacer(modifier = Modifier.height(22.dp))
                        }
                    }
                }
            }
        }
    }
}

private fun convertWordParagraphToBijoy(p: WordBlock.RichParagraph): WordBlock.RichParagraph =
    p.copy(
        runs = p.runs.map { r ->
            r.copy(text = BijoyUnicodeConverter.convertToUnicode(r.text))
        }
    )

private fun convertWordBlocksToBijoy(blocks: List<WordBlock>): List<WordBlock> = blocks.map { block ->
    when (block) {
        is WordBlock.RichParagraph -> convertWordParagraphToBijoy(block)
        is WordBlock.Table -> block.copy(
            rows = block.rows.map { row ->
                row.copy(
                    cells = row.cells.map { cell ->
                        cell.copy(paragraphs = cell.paragraphs.map(::convertWordParagraphToBijoy))
                    }
                )
            }
        )
        is WordBlock.ImageBlock -> block
        is WordBlock.PageBreak -> block
    }
}
