package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.browser.BijoyUnicodeConverter
import com.example.browser.DocumentSearchHelper
import com.example.browser.ParsedDocument
import com.example.browser.PptSlide
import com.example.browser.ZoomTransformState

@Composable
internal fun PowerPointViewerBody(
    doc: ParsedDocument.PowerPointDocument,
    searchVisible: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit
) {
    var currentSlideIdx by remember(doc.title) { mutableIntStateOf(0) }
    var showAllSlides by remember(doc.title) { mutableStateOf(false) }
    var forceBijoy by remember(doc.title) { mutableStateOf(false) }
    var currentMatchIdx by remember(doc.title) { mutableIntStateOf(0) }
    var zoomState by remember(doc.title) { mutableStateOf(ZoomTransformState()) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val allSlidesListState = rememberLazyListState()
    val singleSlideScrollState = rememberScrollState()

    val effectiveSlides = remember(doc.slides, forceBijoy) {
        if (!forceBijoy) doc.slides else convertPptSlidesToBijoy(doc.slides)
    }

    if (effectiveSlides.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = doc.note ?: "No slides found in presentation.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val matches = remember(effectiveSlides, searchQuery) {
        DocumentSearchHelper.findPowerPointMatches(effectiveSlides, searchQuery)
    }
    val totalHits = remember(matches) { matches.sumOf { it.matchCount } }

    LaunchedEffect(matches) {
        currentMatchIdx = 0
    }

    val safeMatchIdx = if (matches.isEmpty()) 0 else currentMatchIdx.coerceIn(0, matches.lastIndex)
    val focusedMatch = matches.getOrNull(safeMatchIdx)

    LaunchedEffect(focusedMatch, showAllSlides) {
        if (focusedMatch != null) {
            currentSlideIdx = focusedMatch.slideIndex
            if (showAllSlides) {
                allSlidesListState.animateScrollToItem(focusedMatch.slideIndex)
            }
        }
    }

    val safeIndex = currentSlideIdx.coerceIn(0, effectiveSlides.lastIndex)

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
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (showAllSlides) "${effectiveSlides.size} slides" else "Slide ${safeIndex + 1} / ${effectiveSlides.size}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (!showAllSlides) {
                            IconButton(
                                onClick = {
                                    if (safeIndex > 0) {
                                        currentSlideIdx = safeIndex - 1
                                        zoomState = zoomState.copy(offsetX = 0f, offsetY = 0f)
                                    }
                                },
                                enabled = safeIndex > 0
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous slide")
                            }
                            IconButton(
                                onClick = {
                                    if (safeIndex < effectiveSlides.lastIndex) {
                                        currentSlideIdx = safeIndex + 1
                                        zoomState = zoomState.copy(offsetX = 0f, offsetY = 0f)
                                    }
                                },
                                enabled = safeIndex < effectiveSlides.lastIndex
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next slide")
                            }
                        }
                        FilterChip(
                            selected = forceBijoy,
                            onClick = { forceBijoy = !forceBijoy },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("ppt_bijoy_chip"),
                            label = { Text("Bijoy") }
                        )
                        FilterChip(
                            selected = showAllSlides,
                            onClick = {
                                showAllSlides = !showAllSlides
                                zoomState = zoomState.copy(offsetX = 0f, offsetY = 0f)
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.ViewAgenda, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text(if (showAllSlides) "Single" else "All") }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Pinch or double-tap slide to zoom",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    DocumentZoomControls(
                        zoomState = zoomState,
                        viewportSize = viewportSize,
                        onZoomStateChange = { zoomState = it },
                        tagPrefix = "ppt"
                    )
                }
            }
        }

        DocumentSearchBar(
            visible = searchVisible,
            query = searchQuery,
            placeholder = "Search slides, bullets, tables & notes...",
            statusText = when {
                searchQuery.isBlank() -> "Type to search across ${effectiveSlides.size} slides"
                matches.isEmpty() -> "No matches found"
                else -> "Slide ${focusedMatch!!.slideNumber} • ${safeMatchIdx + 1} / ${matches.size} slides ($totalHits hits)"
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

        val trimmedQuery = searchQuery.trim()
        val matchingSlideIndexSet = remember(matches) { matches.map { it.slideIndex }.toHashSet() }

        DocumentZoomViewport(
            zoomState = zoomState,
            onZoomStateChange = { zoomState = it },
            onViewportSizeChanged = { viewportSize = it },
            verticalScrollableState = if (showAllSlides) allSlidesListState else singleSlideScrollState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (showAllSlides) {
                LazyColumn(
                    state = allSlidesListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 820.dp)
                        .align(Alignment.TopCenter),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(effectiveSlides, key = { _, s -> s.number }) { idx, slide ->
                        SlideCard(
                            slide = slide,
                            searchQuery = trimmedQuery,
                            isFocusedMatch = focusedMatch?.slideIndex == idx
                        )
                    }
                }
            } else {
                val activeSlide = effectiveSlides[safeIndex]
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 820.dp)
                        .align(Alignment.TopCenter)
                        .verticalScroll(singleSlideScrollState)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    SlideCard(
                        slide = activeSlide,
                        searchQuery = trimmedQuery,
                        isFocusedMatch = focusedMatch?.slideIndex == safeIndex
                    )
                }
            }
        }

        if (!showAllSlides) {
            HorizontalDivider()
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(effectiveSlides) { idx, slide ->
                    val selected = idx == safeIndex
                    val hasSearchHit = trimmedQuery.isNotEmpty() && matchingSlideIndexSet.contains(idx)
                    Surface(
                        onClick = {
                            currentSlideIdx = idx
                            zoomState = zoomState.copy(offsetX = 0f, offsetY = 0f)
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = when {
                            selected -> MaterialTheme.colorScheme.primaryContainer
                            hasSearchHit -> Color(0xFFFEF08A).copy(alpha = 0.35f)
                            else -> MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            width = if (selected || hasSearchHit) 2.dp else 1.dp,
                            color = when {
                                selected -> MaterialTheme.colorScheme.primary
                                hasSearchHit -> Color(0xFFF59E0B)
                                else -> MaterialTheme.colorScheme.outlineVariant
                            }
                        ),
                        modifier = Modifier.width(124.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Slide ${slide.number}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = slide.title,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = resolveDocumentFontFamily(slide.title),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlideCard(
    slide: PptSlide,
    searchQuery: String = "",
    isFocusedMatch: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isFocusedMatch) 2.dp else 1.dp,
            color = if (isFocusedMatch) Color(0xFFEA580C) else MaterialTheme.colorScheme.outlineVariant
        ),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        SelectionContainer {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = Color(0xFFEA580C).copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "SLIDE ${slide.number}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFEA580C),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Text(
                    text = remember(slide.title, searchQuery, isFocusedMatch) {
                        buildHighlightedString(slide.title, searchQuery, focused = isFocusedMatch)
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = resolveDocumentFontFamily(slide.title),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (slide.bullets.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    slide.bullets.forEach { bullet ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFEA580C)
                            )
                            Text(
                                text = remember(bullet, searchQuery, isFocusedMatch) {
                                    buildHighlightedString(bullet, searchQuery, focused = isFocusedMatch)
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                fontFamily = resolveDocumentFontFamily(bullet),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                slide.tables.forEach { table ->
                    DocumentTableCard(rows = table, searchQuery = searchQuery)
                }

                if (slide.notes.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "Speaker Notes",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = remember(slide.notes, searchQuery, isFocusedMatch) {
                                    buildHighlightedString(slide.notes, searchQuery, focused = isFocusedMatch)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = resolveDocumentFontFamily(slide.notes),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun convertPptSlidesToBijoy(slides: List<PptSlide>): List<PptSlide> = slides.map { slide ->
    slide.copy(
        title = BijoyUnicodeConverter.convertToUnicode(slide.title),
        bullets = slide.bullets.map { BijoyUnicodeConverter.convertToUnicode(it) },
        tables = slide.tables.map { table ->
            table.map { row ->
                row.map { cell ->
                    if (cell.isBlank()) cell else BijoyUnicodeConverter.convertToUnicode(cell)
                }
            }
        },
        notes = if (slide.notes.isBlank()) slide.notes else BijoyUnicodeConverter.convertToUnicode(slide.notes)
    )
}
