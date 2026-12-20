package com.example.browser

import org.xmlpull.v1.XmlPullParser
import java.util.Locale

internal object DocxRichParser {

    fun parseDocxEntries(title: String, entries: Map<String, ByteArray>): ParsedDocument.WordDocument {
        val docBytes = entries["word/document.xml"]
            ?: error("word/document.xml not found in Word file")

        val themeColors = entries["word/theme/theme1.xml"]?.let(::parseDocxThemeColors).orEmpty()
        val stylesBundle = entries["word/styles.xml"]?.let { parseDocxStylesXml(it, themeColors) }
            ?: StylesBundle(ParaStyleProps(), RunStyleProps(fontSizeSp = 11f), emptyMap())
        val numberingTracker = entries["word/numbering.xml"]?.let(::parseDocxNumberingXml)
        val rels = entries["word/_rels/document.xml.rels"]?.let(::parseDocxRelsXml).orEmpty()

        val blocks = parseDocumentBody(
            docBytes = docBytes,
            entries = entries,
            themeColors = themeColors,
            stylesBundle = stylesBundle,
            numberingTracker = numberingTracker,
            rels = rels
        )

        val note = if (blocks.isEmpty()) "No readable content found in this Word document." else null
        return ParsedDocument.WordDocument(title = title, blocks = blocks, note = note)
    }

    internal fun parseHexColor(hex: String?): Long? = parseDocxHexColor(hex)

    fun parseRtfDocument(title: String, rtfBytes: ByteArray): ParsedDocument.WordDocument =
        RtfDocumentParser.parseRtfDocument(title, rtfBytes)

    private fun parseDocumentBody(
        docBytes: ByteArray,
        entries: Map<String, ByteArray>,
        themeColors: Map<String, Long>,
        stylesBundle: StylesBundle,
        numberingTracker: DocxNumberingTracker?,
        rels: Map<String, RelTarget>
    ): List<WordBlock> {
        val blocks = mutableListOf<WordBlock>()
        val parser = newDocxXmlParser(docBytes)

        var pageCounter = 1
        var consecutiveBlankParas = 0

        var inTable = false
        var tableColWeights = mutableListOf<Float>()
        var tableHasBorders = true
        var tableRows = mutableListOf<WordTableRow>()
        var inTblPr = false
        var inTblBorders = false

        var inRow = false
        var rowIsHeader = false
        var rowCells = mutableListOf<WordTableCell>()
        var inTrPr = false

        var inCell = false
        var cellParagraphs = mutableListOf<WordBlock.RichParagraph>()
        var cellColSpan = 1
        var cellVMergeContinue = false
        var cellWidthTwips: Float? = null
        var cellShadingArgb: Long? = null
        var cellVerticalCenter = false
        var cellHasBorders = true
        var inTcPr = false
        var inTcBorders = false

        var inParagraph = false
        var inPPr = false
        var inPBdr = false
        var paraStyleId = ""
        var paraProps = ParaStyleProps()
        var paraDefaultRunProps = RunStyleProps()
        val runs = mutableListOf<WordRun>()

        var activeLinkUrl: String? = null

        var inRun = false
        var inRPr = false
        var runStyleId = ""
        var runProps = RunStyleProps()
        val runTextBuf = StringBuilder()
        var inText = false

        var inDrawing = false
        var drawingExtentW: Float? = null
        var drawingExtentH: Float? = null
        var drawingAlt = ""
        var pendingImage: WordBlock.ImageBlock? = null

        fun resolveCurrentParaState(): Triple<ParaStyleProps, RunStyleProps, Int> {
            val styleDef = stylesBundle.styles[paraStyleId]
            val mergedPara = stylesBundle.defaultPara.copy()
            styleDef?.let { mergedPara.overlayFrom(it.paraProps) }
            mergedPara.overlayFrom(paraProps)

            val mergedRun = stylesBundle.defaultRun.copy()
            styleDef?.let { mergedRun.overlayFrom(it.runProps) }
            mergedRun.overlayFrom(paraDefaultRunProps)

            val styleName = styleDef?.name.orEmpty()
            val headingLevel = detectDocxHeadingLevel(
                styleId = paraStyleId,
                styleName = styleName,
                outlineLvl = mergedPara.outlineLvl
            )
            return Triple(mergedPara, mergedRun, headingLevel)
        }

        fun flushRun() {
            if (runTextBuf.isEmpty()) return
            val (_, paraRunDefaults, headingLevel) = resolveCurrentParaState()
            val effective = paraRunDefaults.copy()
            if (runStyleId.isNotBlank()) {
                stylesBundle.styles[runStyleId]?.let { effective.overlayFrom(it.runProps) }
            }
            effective.overlayFrom(runProps)

            var rawText = runTextBuf.toString()
            val shouldConvertBijoy = effective.isBijoyFont == true ||
                (effective.isBijoyFont == null && BijoyUnicodeConverter.looksLikeBijoyAnsi(rawText))
            if (shouldConvertBijoy) {
                rawText = BijoyUnicodeConverter.convertToUnicode(rawText)
            } else if (effective.caps == true) {
                rawText = rawText.uppercase(Locale.getDefault())
            }

            val isLink = !activeLinkUrl.isNullOrBlank()
            val finalColor = effective.colorArgb ?: if (isLink) 0xFF1A56DB else null
            val finalUnderline = effective.underline ?: isLink
            val finalSize = effective.fontSizeSp ?: when (headingLevel) {
                1 -> 20f
                2 -> 16f
                3 -> 14f
                4 -> 12.5f
                else -> null
            }
            val finalBold = effective.bold ?: (headingLevel in 1..3)

            runs.add(
                WordRun(
                    text = rawText,
                    isBold = finalBold,
                    isItalic = effective.italic == true,
                    isUnderline = finalUnderline,
                    isStrikethrough = effective.strike == true,
                    fontSizeSp = finalSize,
                    colorArgb = finalColor,
                    highlightArgb = effective.highlightArgb,
                    verticalAlign = effective.verticalAlign ?: WordVerticalAlign.BASELINE,
                    isMonospace = effective.isMonospace == true,
                    isSerif = effective.isSerif == true,
                    linkUrl = activeLinkUrl
                )
            )
            runTextBuf.clear()
        }

        fun emitImageIfAny(imageBytes: ByteArray, widthDp: Float?, heightDp: Float?, alt: String, align: WordTextAlign) {
            if (inTable && inCell) return
            blocks.add(
                WordBlock.ImageBlock(
                    bytes = imageBytes,
                    widthDp = widthDp,
                    heightDp = heightDp,
                    align = align,
                    altText = alt
                )
            )
            consecutiveBlankParas = 0
        }

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.docxLocalTag()
                    when (tag) {
                        "tbl" -> if (!inTable) {
                            inTable = true
                            tableColWeights = mutableListOf()
                            tableHasBorders = true
                            tableRows = mutableListOf()
                        }
                        "tblPr" -> if (inTable && !inRow) inTblPr = true
                        "tblBorders" -> if (inTblPr) inTblBorders = true
                        "gridCol" -> if (inTable && !inRow) {
                            val w = parser.docxAttr("w")?.toFloatOrNull()
                            if (w != null && w > 0f) tableColWeights.add(w)
                        }
                        "tr" -> if (inTable && !inRow) {
                            inRow = true
                            rowIsHeader = false
                            rowCells = mutableListOf()
                        }
                        "trPr" -> if (inRow && !inCell) inTrPr = true
                        "tblHeader" -> if (inTrPr) rowIsHeader = true
                        "tc" -> if (inRow && !inCell) {
                            inCell = true
                            cellParagraphs = mutableListOf()
                            cellColSpan = 1
                            cellVMergeContinue = false
                            cellWidthTwips = null
                            cellShadingArgb = null
                            cellVerticalCenter = false
                            cellHasBorders = tableHasBorders
                        }
                        "tcPr" -> if (inCell && !inParagraph) inTcPr = true
                        "tcBorders" -> if (inTcPr) inTcBorders = true
                        "gridSpan" -> if (inTcPr) {
                            cellColSpan = (parser.docxAttr("val")?.toIntOrNull() ?: 1).coerceAtLeast(1)
                        }
                        "vMerge" -> if (inTcPr) {
                            val v = parser.docxAttr("val")
                            if (v == null || v == "continue") {
                                cellVMergeContinue = true
                            }
                        }
                        "tcW" -> if (inTcPr) {
                            val type = parser.docxAttr("type").orEmpty()
                            val w = parser.docxAttr("w")?.toFloatOrNull()
                            if (w != null && w > 0f && type != "auto") {
                                cellWidthTwips = w
                            }
                        }
                        "vAlign" -> if (inTcPr) {
                            cellVerticalCenter = parser.docxAttr("val").equals("center", ignoreCase = true)
                        }
                        "p" -> {
                            inParagraph = true
                            inPPr = false
                            inPBdr = false
                            paraStyleId = ""
                            paraProps = ParaStyleProps()
                            paraDefaultRunProps = RunStyleProps()
                            runs.clear()
                            pendingImage = null
                        }
                        "pPr" -> if (inParagraph && !inRun) {
                            inPPr = true
                            inPBdr = false
                        }
                        "pBdr" -> if (inPPr) inPBdr = true
                        "pStyle" -> if (inPPr) {
                            paraStyleId = parser.docxAttr("val").orEmpty()
                        }
                        "hyperlink" -> if (inParagraph) {
                            val rId = parser.docxAttr("id")
                            val anchor = parser.docxAttr("anchor")
                            val rel = rId?.let { rels[it] }
                            activeLinkUrl = when {
                                rel != null && rel.target.isNotBlank() -> rel.target
                                !anchor.isNullOrBlank() -> "#$anchor"
                                else -> null
                            }
                        }
                        "r" -> if (inParagraph) {
                            inRun = true
                            inRPr = false
                            runStyleId = ""
                            runProps = RunStyleProps()
                            runTextBuf.clear()
                        }
                        "rPr" -> when {
                            inRun -> inRPr = true
                            inPPr -> inRPr = true
                        }
                        "rStyle" -> if (inRPr && inRun) {
                            runStyleId = parser.docxAttr("val").orEmpty()
                        }
                        "drawing", "pict" -> if (inRun) {
                            inDrawing = true
                            drawingExtentW = null
                            drawingExtentH = null
                            drawingAlt = ""
                        }
                        "extent" -> if (inDrawing) {
                            val cx = parser.docxAttr("cx")?.toFloatOrNull()
                            val cy = parser.docxAttr("cy")?.toFloatOrNull()
                            if (cx != null && cx > 0f) drawingExtentW = (cx / 9525f).coerceIn(24f, 640f)
                            if (cy != null && cy > 0f) drawingExtentH = (cy / 9525f).coerceIn(24f, 840f)
                        }
                        "docPr" -> if (inDrawing) {
                            drawingAlt = parser.docxAttr("descr").orEmpty().ifBlank { parser.docxAttr("name").orEmpty() }
                        }
                        "blip", "imagedata" -> if (inDrawing) {
                            val rId = parser.docxAttr("embed") ?: parser.docxAttr("id")
                            val relTarget = rId?.let { rels[it] }
                            if (relTarget != null && !relTarget.external) {
                                val normalizedPath = resolveWordRelPath(relTarget.target)
                                val imgBytes = entries[normalizedPath]
                                if (imgBytes != null && imgBytes.isNotEmpty()) {
                                    pendingImage = WordBlock.ImageBlock(
                                        bytes = imgBytes,
                                        widthDp = drawingExtentW,
                                        heightDp = drawingExtentH,
                                        align = WordTextAlign.CENTER,
                                        altText = drawingAlt
                                    )
                                }
                            }
                        }
                        "t" -> if (inRun && !inDrawing) inText = true
                        "tab" -> if (inRun && !inDrawing) runTextBuf.append("    ")
                        "noBreakHyphen" -> if (inRun && !inDrawing) runTextBuf.append('-')
                        "br", "cr" -> if (inParagraph && !inDrawing) {
                            val brType = parser.docxAttr("type")
                            if (brType.equals("page", ignoreCase = true) && !inTable) {
                                flushRun()
                                pageCounter++
                                blocks.add(WordBlock.PageBreak(pageCounter))
                            } else if (inRun) {
                                runTextBuf.append('\n')
                            }
                        }
                        "sym" -> if (inRun && !inDrawing) {
                            val charHex = parser.docxAttr("char")
                            val code = charHex?.toIntOrNull(16)
                            if (code != null) {
                                runTextBuf.append(mapDocxSymbolChar(code))
                            }
                        }
                        else -> {
                            when {
                                inTblBorders && tag in setOf("top", "bottom", "left", "right", "insideH", "insideV") -> {
                                    val bVal = parser.docxAttr("val")
                                    if (bVal.equals("none", ignoreCase = true) || bVal.equals("nil", ignoreCase = true)) {
                                        if (tag == "insideH" || tag == "insideV" || tag == "left" || tag == "right") {
                                            tableHasBorders = false
                                        }
                                    }
                                }
                                inTcBorders && tag in setOf("top", "bottom", "left", "right") -> {
                                    val bVal = parser.docxAttr("val")
                                    if (bVal.equals("none", ignoreCase = true) || bVal.equals("nil", ignoreCase = true)) {
                                        cellHasBorders = false
                                    }
                                }
                                inTcPr && tag == "shd" -> {
                                    val fill = parser.docxAttr("fill")
                                    if (!fill.isNullOrBlank() && !fill.equals("auto", ignoreCase = true)) {
                                        cellShadingArgb = parseDocxHexColor(fill)
                                    }
                                }
                                inRun && inRPr -> applyDocxRunPropertyTag(parser, tag, runProps, themeColors)
                                inPPr && inRPr -> applyDocxRunPropertyTag(parser, tag, paraDefaultRunProps, themeColors)
                                inPPr -> applyDocxParaPropertyTag(parser, tag, paraProps, inPBdr, themeColors)
                            }
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText && inRun) {
                        runTextBuf.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.docxLocalTag()
                    when (tag) {
                        "t" -> inText = false
                        "drawing", "pict" -> inDrawing = false
                        "rPr" -> inRPr = false
                        "r" -> {
                            flushRun()
                            inRun = false
                            inRPr = false
                        }
                        "hyperlink" -> activeLinkUrl = null
                        "pBdr" -> inPBdr = false
                        "pPr" -> {
                            inPPr = false
                            inPBdr = false
                        }
                        "p" -> {
                            val (mergedPara, _, headingLevel) = resolveCurrentParaState()
                            if (mergedPara.pageBreakBefore == true && !inTable && blocks.isNotEmpty()) {
                                pageCounter++
                                blocks.add(WordBlock.PageBreak(pageCounter))
                            }

                            val mergedRuns = coalesceWordRuns(runs)
                            val nonEmptyText = mergedRuns.any { it.text.isNotBlank() }

                            val numId = mergedPara.numId
                            val ilvl = (mergedPara.ilvl ?: 0).coerceIn(0, 8)
                            val listRes = if (!numId.isNullOrBlank() && numId != "0" && nonEmptyText) {
                                numberingTracker?.nextMarker(numId, ilvl)
                                    ?: (if (ilvl % 2 == 0) "•" else "◦") to null
                            } else null

                            val leftIndent = (mergedPara.leftIndentDp ?: listRes?.second ?: 0f) +
                                (if (listRes != null && mergedPara.leftIndentDp == null) ilvl * 16f else 0f)

                            val paraFormat = WordParagraphFormat(
                                align = mergedPara.align ?: WordTextAlign.START,
                                leftIndentDp = leftIndent.coerceIn(0f, 160f),
                                firstLineIndentDp = (mergedPara.firstLineIndentDp ?: 0f).coerceIn(-40f, 120f),
                                spaceBeforeDp = (mergedPara.spaceBeforeDp ?: if (headingLevel > 0) 8f else 0f).coerceIn(0f, 40f),
                                spaceAfterDp = (mergedPara.spaceAfterDp ?: if (inTable) 2f else 5f).coerceIn(0f, 36f),
                                lineSpacingMultiplier = (mergedPara.lineSpacingMult ?: 1.32f).coerceIn(1.05f, 2.2f),
                                shadingArgb = mergedPara.shadingArgb,
                                hasLeftBorder = mergedPara.hasLeftBorder == true,
                                leftBorderColorArgb = mergedPara.leftBorderColorArgb,
                                hasBottomBorder = mergedPara.hasBottomBorder == true
                            )

                            if (inTable && inCell) {
                                if (nonEmptyText || cellParagraphs.isEmpty()) {
                                    cellParagraphs.add(
                                        WordBlock.RichParagraph(
                                            runs = if (nonEmptyText) mergedRuns else emptyList(),
                                            headingLevel = headingLevel,
                                            listMarker = listRes?.first?.takeIf { it.isNotBlank() },
                                            listLevel = ilvl,
                                            format = paraFormat
                                        )
                                    )
                                }
                            } else {
                                pendingImage?.let { img ->
                                    emitImageIfAny(
                                        imageBytes = img.bytes,
                                        widthDp = img.widthDp,
                                        heightDp = img.heightDp,
                                        alt = img.altText,
                                        align = paraFormat.align
                                    )
                                }
                                if (nonEmptyText) {
                                    consecutiveBlankParas = 0
                                    blocks.add(
                                        WordBlock.RichParagraph(
                                            runs = mergedRuns,
                                            headingLevel = headingLevel,
                                            listMarker = listRes?.first?.takeIf { it.isNotBlank() },
                                            listLevel = ilvl,
                                            format = paraFormat
                                        )
                                    )
                                } else if (pendingImage == null && blocks.isNotEmpty() && consecutiveBlankParas < 2) {
                                    consecutiveBlankParas++
                                    blocks.add(
                                        WordBlock.RichParagraph(
                                            runs = emptyList(),
                                            format = paraFormat.copy(spaceAfterDp = paraFormat.spaceAfterDp.coerceAtLeast(8f))
                                        )
                                    )
                                }
                            }
                            pendingImage = null
                            inParagraph = false
                        }
                        "tcBorders" -> inTcBorders = false
                        "tcPr" -> {
                            inTcPr = false
                            inTcBorders = false
                        }
                        "tc" -> if (inRow && inCell) {
                            rowCells.add(
                                WordTableCell(
                                    paragraphs = cellParagraphs.toList(),
                                    colSpan = cellColSpan,
                                    vMergeContinue = cellVMergeContinue,
                                    widthWeight = cellWidthTwips,
                                    shadingArgb = cellShadingArgb,
                                    verticalCenter = cellVerticalCenter,
                                    hasBorders = cellHasBorders
                                )
                            )
                            inCell = false
                        }
                        "trPr" -> inTrPr = false
                        "tr" -> if (inTable && inRow) {
                            if (rowCells.isNotEmpty()) {
                                tableRows.add(WordTableRow(cells = rowCells.toList(), isHeader = rowIsHeader))
                            }
                            inRow = false
                        }
                        "tblBorders" -> inTblBorders = false
                        "tblPr" -> {
                            inTblPr = false
                            inTblBorders = false
                        }
                        "tbl" -> if (inTable) {
                            if (tableRows.isNotEmpty()) {
                                val normalizedCols = normalizeDocxColumnWidths(tableColWeights, tableRows)
                                blocks.add(
                                    WordBlock.Table(
                                        rows = tableRows.toList(),
                                        columnWidths = normalizedCols,
                                        hasBorders = tableHasBorders
                                    )
                                )
                                consecutiveBlankParas = 0
                            }
                            inTable = false
                        }
                    }
                }
            }
            event = parser.next()
        }

        while (blocks.lastOrNull()?.let { it is WordBlock.RichParagraph && it.runs.isEmpty() } == true) {
            blocks.removeAt(blocks.lastIndex)
        }
        return blocks
    }
}
