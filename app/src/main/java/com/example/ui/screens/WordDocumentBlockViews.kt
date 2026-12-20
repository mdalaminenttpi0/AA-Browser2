package com.example.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.browser.WordBlock
import com.example.browser.WordRun
import com.example.browser.WordTextAlign
import com.example.browser.WordVerticalAlign

@Composable
internal fun RichParagraphBlockView(
    block: WordBlock.RichParagraph,
    textScale: Float,
    defaultTextColor: Color,
    subtleBorderColor: Color,
    adaptDarkColors: Boolean,
    searchQuery: String,
    inTableCell: Boolean = false
) {
    val fmt = block.format
    if (block.runs.isEmpty()) {
        if (!inTableCell) {
            Spacer(modifier = Modifier.height((fmt.spaceAfterDp.coerceAtLeast(8f) * textScale).dp))
        }
        return
    }

    val topPad = if (inTableCell) 1.dp else (fmt.spaceBeforeDp * textScale.coerceAtMost(1.2f)).dp
    val bottomPad = if (inTableCell) 2.dp else (fmt.spaceAfterDp * textScale.coerceAtMost(1.2f)).dp
    val startPad = if (inTableCell) (fmt.leftIndentDp * 0.4f).dp else fmt.leftIndentDp.dp

    val textAlign = when (fmt.align) {
        WordTextAlign.START -> TextAlign.Start
        WordTextAlign.CENTER -> TextAlign.Center
        WordTextAlign.END -> TextAlign.End
        WordTextAlign.JUSTIFY -> TextAlign.Justify
    }

    val baseFontSize = if (inTableCell) 12.5f else 14f
    val maxRunSize = block.runs.maxOfOrNull { it.fontSizeSp ?: baseFontSize } ?: baseFontSize
    val computedLineHeight = (maxRunSize * textScale * fmt.lineSpacingMultiplier).coerceAtLeast(16f).sp

    val annotated = remember(block.runs, textScale, defaultTextColor, adaptDarkColors, searchQuery) {
        buildWordAnnotatedString(
            runs = block.runs,
            defaultFontSizeSp = baseFontSize,
            textScale = textScale,
            defaultTextColor = defaultTextColor,
            adaptDarkColors = adaptDarkColors,
            searchQuery = searchQuery,
            firstLineIndentDp = if (block.listMarker == null) fmt.firstLineIndentDp else 0f,
            lineHeightSp = computedLineHeight.value
        )
    }

    val shadingModifier = if (fmt.shadingArgb != null) {
        Modifier
            .background(Color(fmt.shadingArgb), RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    } else {
        Modifier
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startPad, top = topPad, bottom = bottomPad)
            .then(shadingModifier)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (fmt.hasLeftBorder) {
                        Modifier.padding(start = 2.dp)
                    } else {
                        Modifier
                    }
                ),
            verticalAlignment = Alignment.Top
        ) {
            if (fmt.hasLeftBorder) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(20.dp)
                        .background(
                            fmt.leftBorderColorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.primary,
                            RoundedCornerShape(2.dp)
                        )
                )
                Spacer(modifier = Modifier.width(8.dp))
            }

            if (!block.listMarker.isNullOrBlank()) {
                val firstRunColor = block.runs.firstOrNull()?.colorArgb?.let {
                    adaptWordColor(Color(it), adaptDarkColors)
                } ?: defaultTextColor
                Text(
                    text = block.listMarker,
                    fontSize = (baseFontSize * textScale).sp,
                    lineHeight = computedLineHeight,
                    fontWeight = FontWeight.Medium,
                    color = firstRunColor,
                    modifier = Modifier
                        .widthIn(min = 20.dp)
                        .padding(end = 6.dp)
                )
            }

            Text(
                text = annotated,
                textAlign = textAlign,
                lineHeight = computedLineHeight,
                color = defaultTextColor,
                modifier = Modifier.weight(1f)
            )
        }

        if (fmt.hasBottomBorder) {
            HorizontalDivider(
                thickness = 1.dp,
                color = subtleBorderColor,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

internal fun buildWordAnnotatedString(
    runs: List<WordRun>,
    defaultFontSizeSp: Float,
    textScale: Float,
    defaultTextColor: Color,
    adaptDarkColors: Boolean,
    searchQuery: String,
    firstLineIndentDp: Float,
    lineHeightSp: Float
): AnnotatedString = buildAnnotatedString {
    val hasFirstLineIndent = firstLineIndentDp > 1f
    if (hasFirstLineIndent) {
        pushStyle(
            ParagraphStyle(
                textIndent = TextIndent(firstLine = (firstLineIndentDp * textScale).sp),
                lineHeight = lineHeightSp.sp
            )
        )
    }

    runs.forEach { run ->
        val rawSize = run.fontSizeSp ?: defaultFontSizeSp
        val scaledSize = when (run.verticalAlign) {
            WordVerticalAlign.SUPERSCRIPT, WordVerticalAlign.SUBSCRIPT -> rawSize * textScale * 0.72f
            WordVerticalAlign.BASELINE -> rawSize * textScale
        }
        val runColor = run.colorArgb?.let { adaptWordColor(Color(it), adaptDarkColors) } ?: defaultTextColor
        val decorations = buildList {
            if (run.isUnderline) add(TextDecoration.Underline)
            if (run.isStrikethrough) add(TextDecoration.LineThrough)
        }
        val spanStyle = SpanStyle(
            fontWeight = if (run.isBold) FontWeight.Bold else FontWeight.Normal,
            fontStyle = if (run.isItalic) FontStyle.Italic else FontStyle.Normal,
            textDecoration = if (decorations.isNotEmpty()) TextDecoration.combine(decorations) else TextDecoration.None,
            fontSize = scaledSize.sp,
            color = runColor,
            background = run.highlightArgb?.let { Color(it) } ?: Color.Unspecified,
            baselineShift = when (run.verticalAlign) {
                WordVerticalAlign.SUPERSCRIPT -> BaselineShift.Superscript
                WordVerticalAlign.SUBSCRIPT -> BaselineShift.Subscript
                WordVerticalAlign.BASELINE -> null
            },
            fontFamily = resolveDocumentFontFamily(
                text = run.text,
                isMonospace = run.isMonospace,
                isSerif = run.isSerif
            )
        )

        val externalUrl = run.linkUrl?.takeIf { url ->
            url.startsWith("http://", ignoreCase = true) ||
                url.startsWith("https://", ignoreCase = true) ||
                url.startsWith("mailto:", ignoreCase = true)
        }

        if (externalUrl != null) {
            pushLink(
                LinkAnnotation.Url(
                    url = externalUrl,
                    styles = TextLinkStyles(style = spanStyle)
                )
            )
        } else {
            pushStyle(spanStyle)
        }

        if (searchQuery.isBlank()) {
            append(run.text)
        } else {
            appendWithSearchHighlight(run.text, searchQuery)
        }

        pop()
    }

    if (hasFirstLineIndent) {
        pop()
    }
}

private fun AnnotatedString.Builder.appendWithSearchHighlight(text: String, query: String) {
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
                background = Color(0xFFFDE047),
                color = Color(0xFF111827),
                fontWeight = FontWeight.Bold
            )
        ) {
            append(text.substring(hit, hit + query.length))
        }
        start = hit + query.length
    }
}

internal fun adaptWordColor(color: Color, adaptDarkColors: Boolean): Color {
    if (!adaptDarkColors) return color
    return if (color.luminance() < 0.14f) Color(0xFFE5E7EB) else color
}

@Composable
internal fun WordRichTableCard(
    table: WordBlock.Table,
    textScale: Float,
    defaultTextColor: Color,
    subtleBorderColor: Color,
    paperMode: Boolean,
    adaptDarkColors: Boolean,
    searchQuery: String
) {
    val colWeights = remember(table.columnWidths, table.rows) {
        if (table.columnWidths.isNotEmpty()) table.columnWidths
        else {
            val cols = table.rows.maxOfOrNull { r -> r.cells.sumOf { it.colSpan } }?.coerceAtLeast(1) ?: 1
            List(cols) { 1f / cols }
        }
    }
    val totalCols = colWeights.size.coerceAtLeast(1)
    val useHorizontalScroll = totalCols > 5
    val totalScrollWidthDp = (totalCols * 124f).coerceAtLeast(520f)
    val outerBorder = if (table.hasBorders) BorderStroke(0.8.dp, subtleBorderColor) else null

    Surface(
        shape = RoundedCornerShape(4.dp),
        border = outerBorder,
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        val columnModifier = if (useHorizontalScroll) {
            Modifier.horizontalScroll(rememberScrollState())
        } else {
            Modifier.fillMaxWidth()
        }

        Column(modifier = columnModifier) {
            table.rows.forEach { row ->
                Row(
                    modifier = (if (useHorizontalScroll) Modifier.width(totalScrollWidthDp.dp) else Modifier.fillMaxWidth())
                        .height(IntrinsicSize.Min)
                ) {
                    var colCursor = 0
                    row.cells.forEach { cell ->
                        val span = cell.colSpan.coerceAtLeast(1)
                        val spanWeight = (0 until span).sumOf { offset ->
                            colWeights.getOrElse(colCursor + offset) { 1f / totalCols }.toDouble()
                        }.toFloat().coerceAtLeast(0.05f)
                        colCursor += span

                        val cellBg = when {
                            cell.shadingArgb != null -> {
                                val rawBg = Color(cell.shadingArgb)
                                if (adaptDarkColors && rawBg.luminance() > 0.72f) {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                } else rawBg
                            }
                            row.isHeader -> {
                                if (paperMode) Color(0xFFF1F5F9)
                                else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                            }
                            else -> Color.Transparent
                        }

                        val cellBorder = if (table.hasBorders && cell.hasBorders) {
                            Modifier.border(0.5.dp, subtleBorderColor.copy(alpha = 0.8f))
                        } else {
                            Modifier
                        }

                        val cellWidthModifier = if (useHorizontalScroll) {
                            Modifier.width((spanWeight * totalScrollWidthDp).dp)
                        } else {
                            Modifier.weight(spanWeight)
                        }

                        Box(
                            contentAlignment = if (cell.verticalCenter) Alignment.CenterStart else Alignment.TopStart,
                            modifier = cellWidthModifier
                                .fillMaxHeight()
                                .background(cellBg)
                                .then(cellBorder)
                                .padding(horizontal = 7.dp, vertical = 5.dp)
                        ) {
                            if (!cell.vMergeContinue) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    cell.paragraphs.forEach { cellPara ->
                                        val effectivePara = if (row.isHeader) {
                                            cellPara.copy(
                                                runs = cellPara.runs.map { it.copy(isBold = true) }
                                            )
                                        } else {
                                            cellPara
                                        }
                                        RichParagraphBlockView(
                                            block = effectivePara,
                                            textScale = textScale,
                                            defaultTextColor = defaultTextColor,
                                            subtleBorderColor = subtleBorderColor,
                                            adaptDarkColors = adaptDarkColors,
                                            searchQuery = searchQuery,
                                            inTableCell = true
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
}

@Composable
internal fun WordEmbeddedImageView(block: WordBlock.ImageBlock) {
    val imageBitmap = remember(block.bytes) {
        runCatching {
            BitmapFactory.decodeByteArray(block.bytes, 0, block.bytes.size)?.asImageBitmap()
        }.getOrNull()
    } ?: return

    val aspect = (imageBitmap.width.toFloat() / imageBitmap.height.coerceAtLeast(1).toFloat())
        .coerceIn(0.25f, 4.5f)
    val align = when (block.align) {
        WordTextAlign.START -> Alignment.CenterStart
        WordTextAlign.END -> Alignment.CenterEnd
        WordTextAlign.CENTER, WordTextAlign.JUSTIFY -> Alignment.Center
    }

    Box(
        contentAlignment = align,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        val sizeModifier = if (block.widthDp != null) {
            Modifier.widthIn(max = block.widthDp.dp)
        } else {
            Modifier.fillMaxWidth(0.92f)
        }
        Image(
            bitmap = imageBitmap,
            contentDescription = block.altText.ifBlank { "Document image" },
            contentScale = ContentScale.Fit,
            modifier = sizeModifier.aspectRatio(aspect)
        )
    }
}

@Composable
internal fun WordPageBreakDivider(
    pageNumber: Int,
    borderColor: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f), color = borderColor.copy(alpha = 0.7f))
        Text(
            text = "Page $pageNumber",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        HorizontalDivider(modifier = Modifier.weight(1f), color = borderColor.copy(alpha = 0.7f))
    }
}
