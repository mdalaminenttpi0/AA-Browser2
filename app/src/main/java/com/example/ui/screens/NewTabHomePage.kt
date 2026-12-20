package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.browser.moveItemInList
import com.example.data.local.ShortcutEntity
import com.example.data.prefs.BrowserSettings
import com.example.ui.components.AABrowseBrandMark
import com.example.ui.components.AddOrEditSpeedDialDialog
import com.example.ui.components.FolderContentsDialog
import com.example.ui.components.SpeedDialCircleAvatar
import com.example.ui.components.SpeedDialLabelShadow
import com.example.ui.components.WallpaperBackdrop
import com.example.ui.theme.LocalBrowserColors
import com.example.ui.theme.threeDSphere
import com.example.ui.theme.threeDSurface

private sealed interface DialGridSlot {
    data class Entry(val entity: ShortcutEntity) : DialGridSlot
    data object AddButton : DialGridSlot
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NewTabHomePage(
    isIncognito: Boolean,
    settings: BrowserSettings,
    shortcuts: List<ShortcutEntity>,
    onOpenUrl: (String) -> Unit,
    onAddShortcut: (title: String, url: String, parentFolderId: Long?, colorArgb: Long) -> Unit,
    onCreateFolder: (title: String, colorArgb: Long) -> Unit,
    onUpdateShortcut: (item: ShortcutEntity, title: String, url: String, parentFolderId: Long?, colorArgb: Long) -> Unit,
    onMoveShortcutOrder: (itemId: Long, delta: Int) -> Unit,
    onReorderTopLevelShortcuts: (List<Long>) -> Unit = {},
    onDeleteShortcut: (Long) -> Unit,
    onResetSpeedDials: () -> Unit,
    onExportSpeedDial: () -> Unit = {},
    onImportSpeedDial: () -> Unit = {},
    onOpenIconEffects: () -> Unit = {},
    hideBrowseIcons: Boolean = false,
    modifier: Modifier = Modifier
) {
    val semantic = LocalBrowserColors.current

    var editMode by remember { mutableStateOf(false) }
    var openedFolderId by remember { mutableStateOf<Long?>(null) }
    var editingTarget by remember { mutableStateOf<ShortcutEntity?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var addDialogInitialFolderId by remember { mutableStateOf<Long?>(null) }
    var addDialogInitialCreateFolder by remember { mutableStateOf(false) }

    val topLevelItems = remember(shortcuts) {
        shortcuts.filter { it.parentFolderId == null }
    }
    var localTopLevelItems by remember { mutableStateOf(topLevelItems) }
    var draggingShortcutId by remember { mutableStateOf<Long?>(null) }
    var dragPointerRoot by remember { mutableStateOf(Offset.Zero) }
    val cellBounds = remember { mutableStateMapOf<Long, Rect>() }
    val latestOnReorder by rememberUpdatedState(onReorderTopLevelShortcuts)

    LaunchedEffect(topLevelItems, draggingShortcutId) {
        if (draggingShortcutId == null) {
            localTopLevelItems = topLevelItems
        }
    }

    val foldersList = remember(shortcuts) {
        shortcuts.filter { it.isFolder }
    }
    val childrenByFolder = remember(shortcuts) {
        shortcuts.filter { it.parentFolderId != null }.groupBy { it.parentFolderId }
    }
    val openedFolder = remember(shortcuts, openedFolderId) {
        openedFolderId?.let { fId -> shortcuts.firstOrNull { it.id == fId && it.isFolder } }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val columns = when {
            maxWidth >= 820.dp -> 8
            maxWidth >= 340.dp -> 6
            else -> 4
        }
        val iconSize = if (columns >= 6) 50.dp else 54.dp

        if (!isIncognito) {
            WallpaperBackdrop(
                wallpaperStyle = settings.wallpaperStyle,
                customWallpaperPath = settings.customWallpaperPath,
                wallpaperDim = settings.wallpaperDim,
                wallpaperBlur = settings.wallpaperBlur,
                animatedWallpaper = settings.animatedWallpaper,
                animationStyle = settings.animationStyle,
                isDark = semantic.isDark,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF10131C))
            )
        }

        val gridSlots: List<DialGridSlot> = remember(localTopLevelItems) {
            localTopLevelItems.map { DialGridSlot.Entry(it) } + DialGridSlot.AddButton
        }
        val rows = remember(gridSlots, columns) {
            gridSlots.chunked(columns)
        }

        AnimatedVisibility(
            visible = !hideBrowseIcons,
            enter = fadeIn(tween(380)),
            exit = ExitTransition.None,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 920.dp)
                .align(Alignment.TopCenter)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                userScrollEnabled = draggingShortcutId == null,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
            // Top-right Tune / Edit Quick Access bar (bookmarks stay hidden on Start Page)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isIncognito) {
                        Surface(
                            color = Color.Transparent,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.threeDSurface(
                                cornerRadius = 24.dp,
                                baseColor = semantic.privateAccent.copy(alpha = 0.36f),
                                accentRim = semantic.privateAccent,
                                isDark = true,
                                extrudeDp = 3.dp
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VisibilityOff,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Private Tab",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White
                                )
                            }
                        }
                    } else {
                        Surface(
                            onClick = onOpenIconEffects,
                            color = Color.Transparent,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .threeDSurface(
                                    cornerRadius = 24.dp,
                                    baseColor = Color(0xAA111827),
                                    isDark = true,
                                    extrudeDp = 3.dp
                                )
                                .testTag("home_icon_effect_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 6.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AABrowseBrandMark(
                                    effect = settings.iconEffect,
                                    size = 26.dp,
                                    seed = 7
                                )
                                Text(
                                    text = settings.iconEffect.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { editMode = !editMode },
                        modifier = Modifier.testTag("home_edit_speed_dial_button")
                    ) {
                        Icon(
                            imageVector = if (editMode) Icons.Rounded.Check else Icons.Rounded.Tune,
                            contentDescription = if (editMode) "Done editing Speed Dial" else "Edit Speed Dial",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Frosted quick-edit action bar when Edit Mode is toggled on
            item {
                AnimatedVisibility(visible = editMode) {
                    Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .threeDSurface(
                                cornerRadius = 18.dp,
                                baseColor = Color(0xCC111827),
                                isDark = true,
                                extrudeDp = 3.5.dp
                            )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                TextButton(
                                    onClick = {
                                        addDialogInitialFolderId = null
                                        addDialogInitialCreateFolder = false
                                        editingTarget = null
                                        showAddDialog = true
                                    }
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Text(" Site", color = Color.White, fontSize = 12.sp)
                                }
                                TextButton(
                                    onClick = {
                                        addDialogInitialFolderId = null
                                        addDialogInitialCreateFolder = true
                                        editingTarget = null
                                        showAddDialog = true
                                    }
                                ) {
                                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Text(" Folder", color = Color.White, fontSize = 12.sp)
                                }
                                TextButton(onClick = onResetSpeedDials) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Text(" Reset", color = Color.White, fontSize = 12.sp)
                                }
                                TextButton(onClick = { editMode = false }) {
                                    Text("Done", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                TextButton(
                                    onClick = onExportSpeedDial,
                                    modifier = Modifier.testTag("home_export_speed_dial_button")
                                ) {
                                    Icon(Icons.Rounded.FileUpload, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Text(" Export", color = Color.White, fontSize = 12.sp)
                                }
                                TextButton(
                                    onClick = onImportSpeedDial,
                                    modifier = Modifier.testTag("home_import_speed_dial_button")
                                ) {
                                    Icon(Icons.Rounded.FileDownload, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Text(" Import", color = Color.White, fontSize = 12.sp)
                                }
                                Text(
                                    text = "Drag icons to reorder",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Speed Dial Circular Grid with direct drag-to-reorder
            items(rows) { rowSlots ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    rowSlots.forEach { slot ->
                        when (slot) {
                            DialGridSlot.AddButton -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            addDialogInitialFolderId = null
                                            addDialogInitialCreateFolder = false
                                            editingTarget = null
                                            showAddDialog = true
                                        }
                                        .padding(vertical = 4.dp)
                                        .testTag("home_add_shortcut_button")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(iconSize)
                                            .threeDSphere(baseColor = Color(0xAA1E293B), isDark = true, shadowOffsetFactor = 0.14f)
                                            .clip(CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = "Add Speed Dial",
                                            tint = Color.White,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    Text(
                                        text = "",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                        maxLines = 1
                                    )
                                }
                            }

                            is DialGridSlot.Entry -> {
                                val entity = slot.entity
                                val children = if (entity.isFolder) {
                                    childrenByFolder[entity.id].orEmpty()
                                } else {
                                    emptyList()
                                }
                                val isDraggingThis = draggingShortcutId == entity.id
                                val myRect = cellBounds[entity.id]
                                val visualDelta = if (isDraggingThis && myRect != null) {
                                    dragPointerRoot - myRect.center
                                } else {
                                    Offset.Zero
                                }

                                fun startDrag(localOffset: Offset) {
                                    val rect = cellBounds[entity.id] ?: return
                                    draggingShortcutId = entity.id
                                    dragPointerRoot = rect.topLeft + localOffset
                                }

                                fun moveDrag(delta: Offset) {
                                    if (draggingShortcutId != entity.id) return
                                    dragPointerRoot += delta
                                    val hitEntry = cellBounds.entries.firstOrNull { (otherId, otherRect) ->
                                        otherId != entity.id && otherRect.contains(dragPointerRoot)
                                    } ?: return
                                    val currentList = localTopLevelItems
                                    val fromIdx = currentList.indexOfFirst { it.id == entity.id }
                                    val toIdx = currentList.indexOfFirst { it.id == hitEntry.key }
                                    if (fromIdx != -1 && toIdx != -1 && fromIdx != toIdx) {
                                        localTopLevelItems = moveItemInList(currentList, fromIdx, toIdx)
                                    }
                                }

                                fun finishDrag() {
                                    if (draggingShortcutId == entity.id) {
                                        val finalIds = localTopLevelItems.map { it.id }
                                        draggingShortcutId = null
                                        dragPointerRoot = Offset.Zero
                                        latestOnReorder(finalIds)
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .zIndex(if (isDraggingThis) 10f else 0f)
                                        .graphicsLayer {
                                            translationX = visualDelta.x
                                            translationY = visualDelta.y
                                            scaleX = if (isDraggingThis) 1.12f else 1f
                                            scaleY = if (isDraggingThis) 1.12f else 1f
                                        }
                                        .onGloballyPositioned { coords ->
                                            cellBounds[entity.id] = coords.boundsInRoot()
                                        }
                                        .then(
                                            if (editMode) {
                                                Modifier.pointerInput(entity.id, editMode) {
                                                    detectDragGestures(
                                                        onDragStart = { start -> startDrag(start) },
                                                        onDrag = { change, amount ->
                                                            change.consume()
                                                            moveDrag(amount)
                                                        },
                                                        onDragEnd = { finishDrag() },
                                                        onDragCancel = { finishDrag() }
                                                    )
                                                }
                                            } else {
                                                Modifier.pointerInput(entity.id, editMode) {
                                                    detectDragGesturesAfterLongPress(
                                                        onDragStart = { start -> startDrag(start) },
                                                        onDrag = { change, amount ->
                                                            change.consume()
                                                            moveDrag(amount)
                                                        },
                                                        onDragEnd = { finishDrag() },
                                                        onDragCancel = { finishDrag() }
                                                    )
                                                }
                                            }
                                        )
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            if (editMode) {
                                                editingTarget = entity
                                                showAddDialog = true
                                            } else if (entity.isFolder) {
                                                openedFolderId = entity.id
                                            } else {
                                                onOpenUrl(entity.url)
                                            }
                                        }
                                        .padding(vertical = 4.dp)
                                        .testTag("speed_dial_${entity.id}")
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Box(contentAlignment = Alignment.TopEnd) {
                                            SpeedDialCircleAvatar(
                                                item = entity,
                                                folderChildren = children,
                                                size = iconSize,
                                                iconEffect = settings.iconEffect,
                                                effectSeed = entity.id.toInt()
                                            )
                                            if (editMode) {
                                                Box(
                                                    modifier = Modifier
                                                        .offset(x = 4.dp, y = (-4).dp)
                                                        .minimumInteractiveComponentSize()
                                                        .clickable { onDeleteShortcut(entity.id) },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(20.dp)
                                                            .clip(CircleShape)
                                                            .background(MaterialTheme.colorScheme.error),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Close,
                                                            contentDescription = "Remove ${entity.title}",
                                                            tint = Color.White,
                                                            modifier = Modifier.size(12.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        Text(
                                            text = entity.title,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 11.sp,
                                                color = Color.White,
                                                fontWeight = FontWeight.Medium,
                                                shadow = SpeedDialLabelShadow
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    repeat(columns - rowSlots.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(24.dp))
            }
            }
        }
    }

    openedFolder?.let { folder ->
        val folderItems = childrenByFolder[folder.id].orEmpty()
        FolderContentsDialog(
            folder = folder,
            children = folderItems,
            onDismiss = { openedFolderId = null },
            onOpenUrl = onOpenUrl,
            onAddSiteToFolder = { fId ->
                addDialogInitialFolderId = fId
                addDialogInitialCreateFolder = false
                editingTarget = null
                showAddDialog = true
            },
            onEditShortcut = { child ->
                editingTarget = child
                showAddDialog = true
            },
            onEditFolder = { f ->
                editingTarget = f
                showAddDialog = true
            }
        )
    }

    if (showAddDialog) {
        AddOrEditSpeedDialDialog(
            editingItem = editingTarget,
            initialParentFolderId = addDialogInitialFolderId,
            initialCreateFolder = addDialogInitialCreateFolder,
            folders = foldersList,
            onDismiss = {
                showAddDialog = false
                editingTarget = null
                addDialogInitialFolderId = null
                addDialogInitialCreateFolder = false
            },
            onCreateSite = onAddShortcut,
            onCreateFolder = onCreateFolder,
            onUpdateItem = onUpdateShortcut,
            onMoveOrder = onMoveShortcutOrder,
            onDeleteItem = onDeleteShortcut
        )
    }
}
