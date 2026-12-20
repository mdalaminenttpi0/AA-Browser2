package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.browser.BrowserTab
import com.example.ui.theme.LocalBrowserColors
import com.example.ui.theme.threeDSurface

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TopTabStrip(
    activeTab: BrowserTab,
    tabs: List<BrowserTab>,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onMoveTab: (tabId: String, targetIndex: Int) -> Unit,
    onNewTab: () -> Unit
) {
    val semantic = LocalBrowserColors.current

    // Scrollable Top Tab Strip: always keeps "X" close button visible and supports drag-to-reorder
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 2.dp)
    ) {
        val addButtonWidth = 48.dp
        val rawTabsBudget = (maxWidth - addButtonWidth).coerceAtLeast(120.dp)
        val gapDp = 4.dp
        val tabWidth = when {
            tabs.size <= 1 -> minOf(164.dp, rawTabsBudget)
            tabs.size == 2 -> ((rawTabsBudget - gapDp) / 2).coerceIn(104.dp, 156.dp)
            else -> 114.dp
        }
        val density = LocalDensity.current
        val tabSlotPx = with(density) { (tabWidth + gapDp).toPx() }.coerceAtLeast(1f)
        val tabStripState = rememberLazyListState()
        val latestTabs by rememberUpdatedState(tabs)
        val latestOnMoveTab by rememberUpdatedState(onMoveTab)
        var draggingTabId by remember { mutableStateOf<String?>(null) }
        var dragOffsetX by remember { mutableFloatStateOf(0f) }

        LaunchedEffect(activeTab.id, tabs.size) {
            if (draggingTabId != null) return@LaunchedEffect
            val idx = tabs.indexOfFirst { it.id == activeTab.id }
            if (idx >= 0) {
                val isVisible = tabStripState.layoutInfo.visibleItemsInfo.any { it.index == idx }
                if (!isVisible) {
                    tabStripState.animateScrollToItem(idx)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                state = tabStripState,
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(gapDp),
                contentPadding = PaddingValues(end = 4.dp)
            ) {
                itemsIndexed(tabs, key = { _, t -> t.id }) { _, tab ->
                    val selected = tab.id == activeTab.id
                    val isDraggingThis = draggingTabId == tab.id

                    Box(
                        modifier = Modifier
                            .width(tabWidth)
                            .heightIn(min = 48.dp)
                            .zIndex(if (isDraggingThis) 2f else 0f)
                            .graphicsLayer {
                                translationX = if (isDraggingThis) dragOffsetX else 0f
                                scaleX = if (isDraggingThis) 1.04f else 1f
                                scaleY = if (isDraggingThis) 1.04f else 1f
                            }
                            .pointerInput(tab.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggingTabId = tab.id
                                        dragOffsetX = 0f
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffsetX += dragAmount.x
                                        val list = latestTabs
                                        val curIdx = list.indexOfFirst { it.id == tab.id }
                                        if (curIdx != -1) {
                                            val threshold = tabSlotPx * 0.55f
                                            if (dragOffsetX > threshold && curIdx < list.lastIndex) {
                                                latestOnMoveTab(tab.id, curIdx + 1)
                                                dragOffsetX -= tabSlotPx
                                            } else if (dragOffsetX < -threshold && curIdx > 0) {
                                                latestOnMoveTab(tab.id, curIdx - 1)
                                                dragOffsetX += tabSlotPx
                                            }
                                        }
                                    },
                                    onDragEnd = {
                                        draggingTabId = null
                                        dragOffsetX = 0f
                                    },
                                    onDragCancel = {
                                        draggingTabId = null
                                        dragOffsetX = 0f
                                    }
                                )
                            }
                            .clip(RoundedCornerShape(9.dp))
                            .clickable { onSelectTab(tab.id) }
                            .testTag("top_strip_tab_${tab.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(30.dp)
                                .then(
                                    if (selected || isDraggingThis) {
                                        Modifier.threeDSurface(
                                            cornerRadius = 9.dp,
                                            baseColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.94f),
                                            isPressedOrSelected = true,
                                            extrudeDp = if (isDraggingThis) 3.5.dp else 2.dp,
                                            shadowDp = if (isDraggingThis) 6.dp else 3.dp
                                        )
                                    } else {
                                        Modifier.background(
                                            MaterialTheme.colorScheme.surface.copy(alpha = 0.34f),
                                            RoundedCornerShape(9.dp)
                                        )
                                    }
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(start = 6.dp, end = 26.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                when {
                                    tab.isIncognito -> Icon(
                                        imageVector = Icons.Rounded.VisibilityOff,
                                        contentDescription = null,
                                        tint = semantic.privateAccent,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    tab.isHome -> Icon(
                                        imageVector = Icons.Rounded.Home,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    else -> Icon(
                                        imageVector = Icons.Rounded.Public,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                                Text(
                                    text = if (tab.isHome) "Start Page" else tab.title.ifBlank { tab.displayHost },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .minimumInteractiveComponentSize()
                                .clickable { onCloseTab(tab.id) }
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                .testTag("close_top_tab_${tab.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) {
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                                        } else {
                                            Color.Transparent
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cd_close_tab),
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }
                }
            }

            IconButton(
                onClick = onNewTab,
                modifier = Modifier.testTag("top_strip_new_tab")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.new_tab),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun TabsBadgeButton(tabCount: Int, isIncognito: Boolean, onClick: () -> Unit) {
    val semantic = LocalBrowserColors.current
    IconButton(onClick = onClick, modifier = Modifier.testTag("nav_tabs_button")) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .border(
                    width = 2.dp,
                    color = if (isIncognito) semantic.privateAccent else MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(7.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (tabCount > 99) "99" else tabCount.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (isIncognito) semantic.privateAccent else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
internal fun DownloadsBadgeButton(activeCount: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.testTag("nav_downloads_button")) {
        if (activeCount > 0) {
            BadgedBox(badge = { Badge { Text(activeCount.toString()) } }) {
                Icon(Icons.Rounded.Download, contentDescription = stringResource(R.string.cd_downloads))
            }
        } else {
            Icon(Icons.Rounded.Download, contentDescription = stringResource(R.string.cd_downloads))
        }
    }
}
