package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.browser.BrowserTab
import com.example.browser.HOME_URL
import com.example.ui.theme.LocalBrowserColors
import com.example.ui.theme.threeDSurface

private enum class TabFilter(val label: String) {
    ALL("All"),
    STANDARD("Standard"),
    PRIVATE("Private")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabSwitcherScreen(
    tabs: List<BrowserTab>,
    activeTabId: String,
    canReopenClosedTab: Boolean,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onMoveTab: (tabId: String, targetIndex: Int) -> Unit = { _, _ -> },
    onReopenClosedTab: () -> Unit,
    onNewTab: (incognito: Boolean) -> Unit,
    onCloseAllTabs: (incognitoOnly: Boolean) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var filter by remember { mutableStateOf(TabFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var reorderMode by remember { mutableStateOf(false) }
    val semantic = LocalBrowserColors.current

    val displayedTabs = remember(tabs, filter, searchQuery) {
        val byType = when (filter) {
            TabFilter.ALL -> tabs
            TabFilter.STANDARD -> tabs.filterNot { it.isIncognito }
            TabFilter.PRIVATE -> tabs.filter { it.isIncognito }
        }
        val clean = searchQuery.trim()
        if (clean.isEmpty()) byType
        else byType.filter {
            it.title.contains(clean, ignoreCase = true) ||
                it.url.contains(clean, ignoreCase = true)
        }
    }

    val cellBounds = remember { mutableStateMapOf<String, Rect>() }
    var draggingTabId by remember { mutableStateOf<String?>(null) }
    var dragPointerRoot by remember { mutableStateOf(Offset.Zero) }
    val latestTabs by rememberUpdatedState(tabs)
    val latestOnMoveTab by rememberUpdatedState(onMoveTab)
    val canDragReorder = searchQuery.isBlank() && tabs.size > 1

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
                        modifier = Modifier.testTag("tabs_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                title = {
                    Text(
                        text = "${stringResource(R.string.tabs_title)} (${tabs.size})",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    if (tabs.size > 1) {
                        IconButton(
                            onClick = { reorderMode = !reorderMode },
                            modifier = Modifier.testTag("tabs_reorder_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (reorderMode) Icons.Rounded.Check else Icons.Rounded.OpenWith,
                                contentDescription = if (reorderMode) "Done reordering tabs" else "Reorder tabs",
                                tint = if (reorderMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    if (canReopenClosedTab) {
                        IconButton(
                            onClick = onReopenClosedTab,
                            modifier = Modifier.testTag("reopen_closed_tab_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Restore,
                                contentDescription = "Reopen last closed tab"
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            onCloseAllTabs(filter == TabFilter.PRIVATE)
                        },
                        modifier = Modifier.testTag("close_all_tabs_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Close all tabs"
                        )
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = { onNewTab(true) },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("new_private_tab_button"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, semantic.privateAccent)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = null,
                            tint = semantic.privateAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Private",
                            color = semantic.privateAccent
                        )
                    }

                    Button(
                        onClick = { onNewTab(false) },
                        modifier = Modifier
                            .weight(1.4f)
                            .minimumInteractiveComponentSize()
                            .testTag("new_tab_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(text = stringResource(R.string.new_tab))
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (tabs.size >= 3 || searchQuery.isNotEmpty()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    placeholder = { Text("Filter open tabs...") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("tab_search_input")
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TabFilter.entries.forEach { item ->
                    val count = when (item) {
                        TabFilter.ALL -> tabs.size
                        TabFilter.STANDARD -> tabs.count { !it.isIncognito }
                        TabFilter.PRIVATE -> tabs.count { it.isIncognito }
                    }
                    FilterChip(
                        selected = filter == item,
                        onClick = { filter = item },
                        label = { Text("${item.label} ($count)") },
                        modifier = Modifier.testTag("tab_filter_${item.name.lowercase()}")
                    )
                }
            }

            if (reorderMode && canDragReorder) {
                Text(
                    text = "Drag any tab or use arrows to move it",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                )
            }

            if (displayedTabs.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "No tabs in this category",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Tap + New Tab or Private below to open a fresh page.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 164.dp),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    userScrollEnabled = draggingTabId == null,
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(displayedTabs, key = { _, t -> t.id }) { _, tab ->
                        val isDraggingThis = draggingTabId == tab.id
                        val myRect = cellBounds[tab.id]
                        val visualDelta = if (isDraggingThis && myRect != null) {
                            dragPointerRoot - myRect.center
                        } else {
                            Offset.Zero
                        }
                        val fullListIdx = tabs.indexOfFirst { it.id == tab.id }

                        fun handleDragStart(localOffset: Offset) {
                            val rect = cellBounds[tab.id] ?: return
                            draggingTabId = tab.id
                            dragPointerRoot = rect.topLeft + localOffset
                        }

                        fun handleDragDelta(delta: Offset) {
                            if (draggingTabId != tab.id) return
                            dragPointerRoot += delta
                            val hitEntry = cellBounds.entries.firstOrNull { (otherId, otherRect) ->
                                otherId != tab.id && otherRect.contains(dragPointerRoot)
                            } ?: return
                            val targetIdx = latestTabs.indexOfFirst { it.id == hitEntry.key }
                            if (targetIdx != -1) {
                                latestOnMoveTab(tab.id, targetIdx)
                            }
                        }

                        fun handleDragEnd() {
                            draggingTabId = null
                            dragPointerRoot = Offset.Zero
                        }

                        TabGridCard(
                            tab = tab,
                            isActive = tab.id == activeTabId,
                            reorderMode = reorderMode && canDragReorder,
                            canMoveEarlier = fullListIdx > 0,
                            canMoveLater = fullListIdx in 0 until tabs.lastIndex,
                            onMoveEarlier = {
                                if (fullListIdx > 0) onMoveTab(tab.id, fullListIdx - 1)
                            },
                            onMoveLater = {
                                if (fullListIdx in 0 until tabs.lastIndex) onMoveTab(tab.id, fullListIdx + 1)
                            },
                            onSelect = { onSelectTab(tab.id) },
                            onClose = { onCloseTab(tab.id) },
                            modifier = Modifier
                                .zIndex(if (isDraggingThis) 10f else 0f)
                                .graphicsLayer {
                                    translationX = visualDelta.x
                                    translationY = visualDelta.y
                                    scaleX = if (isDraggingThis) 1.05f else 1f
                                    scaleY = if (isDraggingThis) 1.05f else 1f
                                }
                                .onGloballyPositioned { coords ->
                                    cellBounds[tab.id] = coords.boundsInRoot()
                                }
                                .then(
                                    if (!canDragReorder) {
                                        Modifier
                                    } else if (reorderMode) {
                                        Modifier.pointerInput(tab.id, reorderMode) {
                                            detectDragGestures(
                                                onDragStart = { start -> handleDragStart(start) },
                                                onDrag = { change, amount ->
                                                    change.consume()
                                                    handleDragDelta(amount)
                                                },
                                                onDragEnd = { handleDragEnd() },
                                                onDragCancel = { handleDragEnd() }
                                            )
                                        }
                                    } else {
                                        Modifier.pointerInput(tab.id, reorderMode) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = { start -> handleDragStart(start) },
                                                onDrag = { change, amount ->
                                                    change.consume()
                                                    handleDragDelta(amount)
                                                },
                                                onDragEnd = { handleDragEnd() },
                                                onDragCancel = { handleDragEnd() }
                                            )
                                        }
                                    }
                                )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabGridCard(
    tab: BrowserTab,
    isActive: Boolean,
    reorderMode: Boolean,
    canMoveEarlier: Boolean,
    canMoveLater: Boolean,
    onMoveEarlier: () -> Unit,
    onMoveLater: () -> Unit,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalBrowserColors.current
    val cardColor = if (tab.isIncognito) {
        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surface.copy(alpha = semantic.surfaceOpacity)
    }
    val accentBorder = if (tab.isIncognito) semantic.privateAccent else MaterialTheme.colorScheme.primary

    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(semantic.cardCornerDp.dp),
        color = Color.Transparent,
        modifier = modifier
            .fillMaxWidth()
            .height(if (reorderMode) 172.dp else 152.dp)
            .threeDSurface(
                cornerRadius = semantic.cardCornerDp.dp,
                baseColor = cardColor,
                accentRim = accentBorder,
                isPressedOrSelected = isActive,
                extrudeDp = if (isActive) 4.5.dp else 3.dp
            )
            .testTag("tab_card_${tab.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (tab.favicon != null) {
                        Image(
                            bitmap = tab.favicon.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (tab.isIncognito) {
                                        semantic.privateAccent.copy(alpha = 0.2f)
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (tab.isIncognito) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Public
                                },
                                contentDescription = null,
                                tint = if (tab.isIncognito) {
                                    semantic.privateAccent
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    Text(
                        text = tab.displayHost,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("close_tab_${tab.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_close_tab),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = tab.title.ifBlank {
                        if (tab.url == HOME_URL) "New Tab" else tab.url
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isActive) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "Active",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (tab.isMuted) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeOff,
                                contentDescription = "Muted",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                                    .size(12.dp)
                            )
                        }
                    }
                    if (tab.blockedCount > 0) {
                        Surface(
                            color = semantic.shieldGreen.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = null,
                                    tint = semantic.shieldGreen,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = "${tab.blockedCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.shieldGreen
                                )
                            }
                        }
                    }
                }

                if (reorderMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onMoveEarlier,
                            enabled = canMoveEarlier,
                            modifier = Modifier.testTag("move_tab_left_${tab.id}")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Move tab earlier",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onMoveLater,
                            enabled = canMoveLater,
                            modifier = Modifier.testTag("move_tab_right_${tab.id}")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = "Move tab later",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
