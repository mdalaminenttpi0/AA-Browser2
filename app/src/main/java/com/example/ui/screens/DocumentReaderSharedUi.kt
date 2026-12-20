package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.browser.BijoyUnicodeConverter
import com.example.browser.DOCUMENT_ZOOM_PRESETS
import com.example.browser.DocumentZoomHelper
import com.example.browser.MAX_DOCUMENT_ZOOM
import com.example.browser.MIN_DOCUMENT_ZOOM
import com.example.browser.ZoomTransformState
import com.example.ui.theme.NotoSansBengaliFontFamily
import com.example.ui.theme.NotoSerifBengaliFontFamily
import kotlin.math.roundToInt

@Composable
internal fun DocumentSearchBar(
    visible: Boolean,
    query: String,
    placeholder: String,
    statusText: String?,
    hasNavigation: Boolean,
    canNavigate: Boolean,
    keyboardType: KeyboardType = KeyboardType.Text,
    onQueryChange: (String) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    trailingExtra: (@Composable () -> Unit)? = null
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(visible) {
        if (visible) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 2.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("doc_reader_search_bar")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = placeholder,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = if (query.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { onQueryChange("") },
                                    modifier = Modifier.testTag("doc_reader_search_clear")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear search",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else null,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = keyboardType,
                            imeAction = ImeAction.Search
                        ),
                        keyboardActions = KeyboardActions(
                            onSearch = { if (canNavigate) onNext() }
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focusRequester)
                            .testTag("doc_reader_search_input")
                    )

                    if (hasNavigation) {
                        IconButton(
                            onClick = onPrev,
                            enabled = canNavigate,
                            modifier = Modifier.testTag("doc_reader_search_prev")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowUp,
                                contentDescription = "Previous match"
                            )
                        }
                        IconButton(
                            onClick = onNext,
                            enabled = canNavigate,
                            modifier = Modifier.testTag("doc_reader_search_next")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Next match"
                            )
                        }
                    }

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("doc_reader_search_close")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close search"
                        )
                    }
                }

                if (!statusText.isNullOrBlank() || trailingExtra != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 12.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (!statusText.isNullOrBlank()) {
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        trailingExtra?.invoke()
                    }
                }
            }
        }
    }
}

@Composable
internal fun DocumentZoomControls(
    zoomState: ZoomTransformState,
    viewportSize: IntSize,
    onZoomStateChange: (ZoomTransformState) -> Unit,
    tagPrefix: String,
    modifier: Modifier = Modifier
) {
    var presetMenuExpanded by remember { mutableStateOf(false) }
    val percent = (zoomState.scale * 100f).roundToInt()
    val isZoomed = kotlin.math.abs(zoomState.scale - 1.0f) > 0.02f

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        IconButton(
            onClick = {
                val target = DocumentZoomHelper.stepDocumentZoom(zoomState.scale, zoomIn = false)
                onZoomStateChange(
                    DocumentZoomHelper.applyScaleTarget(
                        current = zoomState,
                        targetScale = target,
                        focusX = viewportSize.width / 2f,
                        focusY = viewportSize.height / 2f,
                        viewportWidth = viewportSize.width.toFloat(),
                        viewportHeight = viewportSize.height.toFloat()
                    )
                )
            },
            enabled = zoomState.scale > MIN_DOCUMENT_ZOOM + 0.01f,
            modifier = Modifier.testTag("${tagPrefix}_zoom_out")
        ) {
            Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out")
        }

        Box {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isZoomed) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surface
                },
                border = BorderStroke(
                    1.dp,
                    if (isZoomed) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                    }
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable { presetMenuExpanded = true }
                    .testTag("${tagPrefix}_zoom_badge")
            ) {
                Text(
                    text = "$percent%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isZoomed) FontWeight.Bold else FontWeight.Medium,
                    color = if (isZoomed) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            DropdownMenu(
                expanded = presetMenuExpanded,
                onDismissRequest = { presetMenuExpanded = false }
            ) {
                DOCUMENT_ZOOM_PRESETS.forEach { preset ->
                    val presetPct = (preset * 100f).roundToInt()
                    val selected = kotlin.math.abs(zoomState.scale - preset) < 0.08f
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (presetPct == 100) "100% (Reset)" else "$presetPct%",
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        onClick = {
                            presetMenuExpanded = false
                            onZoomStateChange(
                                DocumentZoomHelper.applyScaleTarget(
                                    current = zoomState,
                                    targetScale = preset,
                                    focusX = viewportSize.width / 2f,
                                    focusY = viewportSize.height / 2f,
                                    viewportWidth = viewportSize.width.toFloat(),
                                    viewportHeight = viewportSize.height.toFloat()
                                )
                            )
                        }
                    )
                }
            }
        }

        IconButton(
            onClick = {
                val target = DocumentZoomHelper.stepDocumentZoom(zoomState.scale, zoomIn = true)
                onZoomStateChange(
                    DocumentZoomHelper.applyScaleTarget(
                        current = zoomState,
                        targetScale = target,
                        focusX = viewportSize.width / 2f,
                        focusY = viewportSize.height / 2f,
                        viewportWidth = viewportSize.width.toFloat(),
                        viewportHeight = viewportSize.height.toFloat()
                    )
                )
            },
            enabled = zoomState.scale < MAX_DOCUMENT_ZOOM - 0.01f,
            modifier = Modifier.testTag("${tagPrefix}_zoom_in")
        ) {
            Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in")
        }
    }
}

@Composable
internal fun DocumentZoomViewport(
    zoomState: ZoomTransformState,
    onZoomStateChange: (ZoomTransformState) -> Unit,
    onViewportSizeChanged: (IntSize) -> Unit,
    modifier: Modifier = Modifier,
    verticalScrollableState: ScrollableState? = null,
    horizontalScrollableState: ScrollableState? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val liveZoomState = remember { mutableStateOf(zoomState) }
    SideEffect {
        liveZoomState.value = zoomState
    }

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val latestOnZoomStateChange by rememberUpdatedState(onZoomStateChange)
    val latestOnViewportSizeChanged by rememberUpdatedState(onViewportSizeChanged)
    val latestVerticalScroll by rememberUpdatedState(verticalScrollableState)
    val latestHorizontalScroll by rememberUpdatedState(horizontalScrollableState)
    val density = LocalDensity.current

    var lastTapTimeMs by remember { mutableStateOf(0L) }
    var lastTapPosition by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = modifier
            .clipToBounds()
            .onSizeChanged { newSize ->
                viewportSize = newSize
                latestOnViewportSizeChanged(newSize)
                val cur = liveZoomState.value
                val (clampedX, clampedY) = DocumentZoomHelper.clampPanOffset(
                    offsetX = cur.offsetX,
                    offsetY = cur.offsetY,
                    scale = cur.scale,
                    viewportWidth = newSize.width.toFloat(),
                    viewportHeight = newSize.height.toFloat()
                )
                if (clampedX != cur.offsetX || clampedY != cur.offsetY) {
                    val updated = cur.copy(offsetX = clampedX, offsetY = clampedY)
                    liveZoomState.value = updated
                    latestOnZoomStateChange(updated)
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val downTime = System.currentTimeMillis()
                    var hadMultiTouch = false
                    var didPanOrZoom = false
                    var panTouchSlopPassed = false
                    var totalSingleFingerDrag = Offset.Zero

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) {
                            if (!hadMultiTouch && !didPanOrZoom) {
                                val upChange = event.changes.firstOrNull { it.id == down.id }
                                val upPos = upChange?.position ?: down.position
                                val tapDuration = System.currentTimeMillis() - downTime
                                val moved = (upPos - down.position).getDistance()
                                if (tapDuration < 260L && moved < viewConfiguration.touchSlop) {
                                    val now = System.currentTimeMillis()
                                    val maxTapGapPx = with(density) { 36.dp.toPx() }
                                    if (now - lastTapTimeMs < 300L && (upPos - lastTapPosition).getDistance() < maxTapGapPx) {
                                        lastTapTimeMs = 0L
                                        val cur = liveZoomState.value
                                        val target = DocumentZoomHelper.computeDoubleTapTargetZoom(cur.scale)
                                        val next = DocumentZoomHelper.applyScaleTarget(
                                            current = cur,
                                            targetScale = target,
                                            focusX = upPos.x,
                                            focusY = upPos.y,
                                            viewportWidth = viewportSize.width.toFloat(),
                                            viewportHeight = viewportSize.height.toFloat()
                                        )
                                        liveZoomState.value = next
                                        latestOnZoomStateChange(next)
                                    } else {
                                        lastTapTimeMs = now
                                        lastTapPosition = upPos
                                    }
                                }
                            }
                            break
                        }

                        if (pressed.size >= 2) {
                            hadMultiTouch = true
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = false)
                            if (zoomChange != 1f || panChange != Offset.Zero) {
                                didPanOrZoom = true
                                val next = DocumentZoomHelper.applyPinchZoomUpdate(
                                    current = liveZoomState.value,
                                    zoomChange = zoomChange,
                                    panChangeX = panChange.x,
                                    panChangeY = panChange.y,
                                    centroidX = centroid.x,
                                    centroidY = centroid.y,
                                    viewportWidth = viewportSize.width.toFloat(),
                                    viewportHeight = viewportSize.height.toFloat()
                                )
                                liveZoomState.value = next
                                latestOnZoomStateChange(next)
                            }
                            event.changes.forEach { it.consume() }
                        } else if (hadMultiTouch) {
                            event.changes.forEach { it.consume() }
                        } else if (liveZoomState.value.scale > 1.02f) {
                            val change = pressed.first()
                            val delta = change.positionChange()
                            if (!panTouchSlopPassed) {
                                totalSingleFingerDrag += delta
                                if (totalSingleFingerDrag.getDistance() > viewConfiguration.touchSlop) {
                                    panTouchSlopPassed = true
                                }
                            }
                            if (panTouchSlopPassed && delta != Offset.Zero) {
                                didPanOrZoom = true
                                val res = DocumentZoomHelper.applyPanWithOverflow(
                                    current = liveZoomState.value,
                                    deltaX = delta.x,
                                    deltaY = delta.y,
                                    viewportWidth = viewportSize.width.toFloat(),
                                    viewportHeight = viewportSize.height.toFloat()
                                )
                                liveZoomState.value = res.state
                                latestOnZoomStateChange(res.state)
                                if (res.overflowY != 0f) {
                                    latestVerticalScroll?.dispatchRawDelta(-res.overflowY / res.state.scale)
                                }
                                if (res.overflowX != 0f) {
                                    latestHorizontalScroll?.dispatchRawDelta(-res.overflowX / res.state.scale)
                                }
                                change.consume()
                            }
                        }
                    }
                }
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoomState.scale
                    scaleY = zoomState.scale
                    translationX = zoomState.offsetX
                    translationY = zoomState.offsetY
                },
            content = content
        )
    }
}

internal fun buildHighlightedString(
    text: String,
    query: String,
    focused: Boolean = false
): AnnotatedString = buildAnnotatedString {
    if (query.isBlank()) {
        append(text)
    } else {
        var start = 0
        while (start < text.length) {
            val hit = text.indexOf(query, startIndex = start, ignoreCase = true)
            if (hit < 0) {
                append(text.substring(start))
                break
            }
            if (hit > start) {
                append(text.substring(start, hit))
            }
            withStyle(
                SpanStyle(
                    background = if (focused) Color(0xFFFB923C) else Color(0xFFFDE047),
                    color = Color(0xFF111827),
                    fontWeight = FontWeight.Bold
                )
            ) {
                append(text.substring(hit, hit + query.length))
            }
            start = hit + query.length
        }
    }
}

@Composable
internal fun DocumentTableCard(
    rows: List<List<String>>,
    searchQuery: String = ""
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            rows.forEachIndexed { rowIdx, row ->
                Row(
                    modifier = Modifier.background(
                        if (rowIdx == 0) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else if (rowIdx % 2 == 1) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                        else Color.Transparent
                    )
                ) {
                    row.forEach { cell ->
                        Text(
                            text = remember(cell, searchQuery) { buildHighlightedString(cell, searchQuery) },
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = resolveDocumentFontFamily(cell),
                            fontWeight = if (rowIdx == 0) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier
                                .widthIn(min = 96.dp, max = 220.dp)
                                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

internal fun resolveDocumentFontFamily(
    text: String,
    isMonospace: Boolean = false,
    isSerif: Boolean = false
): FontFamily = when {
    BijoyUnicodeConverter.containsUnicodeBengali(text) -> {
        if (isSerif) NotoSerifBengaliFontFamily else NotoSansBengaliFontFamily
    }
    isMonospace -> FontFamily.Monospace
    isSerif -> FontFamily.Serif
    else -> FontFamily.SansSerif
}
