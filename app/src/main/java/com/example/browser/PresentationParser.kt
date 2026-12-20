package com.example.browser

import org.xmlpull.v1.XmlPullParser
import java.io.InputStream

internal object PresentationParser {

    fun parsePptxStream(title: String, input: InputStream): ParsedDocument.PowerPointDocument {
        val entries = readDocumentZipEntries(input) { name ->
            (name.startsWith("ppt/slides/slide") && name.endsWith(".xml")) ||
                (name.startsWith("ppt/notesSlides/notesSlide") && name.endsWith(".xml")) ||
                name == "ppt/presentation.xml" ||
                name == "ppt/_rels/presentation.xml.rels"
        }

        val slidePaths = entries.keys
            .filter { Regex("""^ppt/slides/slide\d+\.xml$""").matches(it) }
            .sortedBy { path ->
                Regex("""slide(\d+)\.xml$""").find(path)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE
            }

        val slides = slidePaths.mapIndexed { idx, path ->
            val slideNum = Regex("""slide(\d+)\.xml$""").find(path)?.groupValues?.get(1)?.toIntOrNull()
                ?: (idx + 1)
            val notesPath = "ppt/notesSlides/notesSlide$slideNum.xml"
            val notesText = entries[notesPath]?.let(::extractPowerPointNotes).orEmpty()
            parseSingleSlideXml(
                slideNumber = idx + 1,
                bytes = entries.getValue(path),
                notes = notesText
            )
        }

        val note = if (slides.isEmpty()) "No slides found in this PowerPoint file." else null
        return ParsedDocument.PowerPointDocument(title = title, slides = slides, note = note)
    }

    private fun parseSingleSlideXml(
        slideNumber: Int,
        bytes: ByteArray,
        notes: String
    ): PptSlide {
        val parser = newDocumentXmlParser(bytes)
        var detectedTitle = ""
        val paragraphs = mutableListOf<String>()
        val tables = mutableListOf<List<List<String>>>()

        var inShape = false
        var shapeIsTitle = false
        var inTable = false
        var inCell = false
        var inParagraph = false
        var inRun = false
        var inRPr = false
        var inDefRPr = false
        var inText = false

        var paraDefaultBijoy = false
        var runFontIsBijoy: Boolean? = null

        val paraBuf = StringBuilder()
        val runBuf = StringBuilder()
        var currentRows = mutableListOf<List<String>>()
        var currentCells = mutableListOf<String>()
        val cellBuf = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "p:sp" -> {
                            inShape = true
                            shapeIsTitle = false
                        }
                        "p:ph" -> {
                            if (inShape) {
                                val type = parser.getAttributeValue(null, "type").orEmpty()
                                if (type == "title" || type == "ctrTitle") {
                                    shapeIsTitle = true
                                }
                            }
                        }
                        "a:tbl" -> {
                            inTable = true
                            currentRows = mutableListOf()
                        }
                        "a:tr" -> if (inTable) currentCells = mutableListOf()
                        "a:tc" -> if (inTable) {
                            inCell = true
                            cellBuf.clear()
                        }
                        "a:p" -> {
                            inParagraph = true
                            paraDefaultBijoy = false
                            inRun = false
                            runFontIsBijoy = null
                            paraBuf.clear()
                            runBuf.clear()
                        }
                        "a:defRPr" -> if (inParagraph) inDefRPr = true
                        "a:r" -> if (inParagraph) {
                            inRun = true
                            runFontIsBijoy = null
                            runBuf.clear()
                        }
                        "a:rPr" -> if (inRun) inRPr = true
                        "a:latin", "a:cs", "a:ea" -> {
                            val typeface = parser.getAttributeValue(null, "typeface")
                            if (!typeface.isNullOrBlank()) {
                                val isBijoy = BijoyUnicodeConverter.isBijoyFontName(typeface)
                                if (inRPr) {
                                    if (runFontIsBijoy != true) runFontIsBijoy = isBijoy
                                } else if (inDefRPr) {
                                    if (isBijoy) paraDefaultBijoy = true
                                }
                            }
                        }
                        "a:t" -> if (inParagraph) {
                            inText = true
                            if (!inRun) runBuf.clear()
                        }
                        "a:br" -> if (inParagraph) paraBuf.append('\n')
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText && inParagraph) {
                        runBuf.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "a:t" -> {
                            if (inText && !inRun) {
                                val raw = runBuf.toString()
                                val useBijoy = paraDefaultBijoy || BijoyUnicodeConverter.looksLikeBijoyAnsi(raw)
                                paraBuf.append(if (useBijoy) BijoyUnicodeConverter.convertToUnicode(raw) else raw)
                                runBuf.clear()
                            }
                            inText = false
                        }
                        "a:rPr" -> inRPr = false
                        "a:defRPr" -> inDefRPr = false
                        "a:r" -> {
                            if (inRun) {
                                val rawRun = runBuf.toString()
                                val useBijoy = runFontIsBijoy ?: (
                                    paraDefaultBijoy || BijoyUnicodeConverter.looksLikeBijoyAnsi(rawRun)
                                )
                                paraBuf.append(
                                    if (useBijoy) BijoyUnicodeConverter.convertToUnicode(rawRun) else rawRun
                                )
                                runBuf.clear()
                                inRun = false
                                runFontIsBijoy = null
                            }
                        }
                        "a:p" -> {
                            val txt = paraBuf.toString().trim()
                            if (txt.isNotEmpty()) {
                                if (inCell) {
                                    if (cellBuf.isNotEmpty()) cellBuf.append('\n')
                                    cellBuf.append(txt)
                                } else if (shapeIsTitle && detectedTitle.isBlank()) {
                                    detectedTitle = txt
                                } else {
                                    paragraphs.add(txt)
                                }
                            }
                            inParagraph = false
                        }
                        "a:tc" -> {
                            if (inTable && inCell) {
                                currentCells.add(cellBuf.toString().trim())
                                inCell = false
                            }
                        }
                        "a:tr" -> {
                            if (inTable && currentCells.isNotEmpty()) {
                                currentRows.add(currentCells.toList())
                            }
                        }
                        "a:tbl" -> {
                            if (inTable && currentRows.isNotEmpty()) {
                                tables.add(currentRows.toList())
                            }
                            inTable = false
                        }
                        "p:sp" -> {
                            inShape = false
                            shapeIsTitle = false
                        }
                    }
                }
            }
            event = parser.next()
        }

        val finalTitle = if (detectedTitle.isNotBlank()) {
            detectedTitle
        } else {
            paragraphs.removeFirstOrNull() ?: "Slide $slideNumber"
        }

        return PptSlide(
            number = slideNumber,
            title = finalTitle,
            bullets = paragraphs,
            tables = tables,
            notes = notes
        )
    }

    private fun extractPowerPointNotes(bytes: ByteArray): String {
        val parser = newDocumentXmlParser(bytes)
        val lines = mutableListOf<String>()
        var inParagraph = false
        var inRun = false
        var inRPr = false
        var runFontIsBijoy: Boolean? = null
        var inText = false
        val buf = StringBuilder()
        val runBuf = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "a:p" -> {
                        inParagraph = true
                        inRun = false
                        runFontIsBijoy = null
                        buf.clear()
                        runBuf.clear()
                    }
                    "a:r" -> if (inParagraph) {
                        inRun = true
                        runFontIsBijoy = null
                        runBuf.clear()
                    }
                    "a:rPr" -> if (inRun) inRPr = true
                    "a:latin", "a:cs", "a:ea" -> if (inRPr) {
                        val typeface = parser.getAttributeValue(null, "typeface")
                        if (!typeface.isNullOrBlank() && BijoyUnicodeConverter.isBijoyFontName(typeface)) {
                            runFontIsBijoy = true
                        }
                    }
                    "a:t" -> if (inParagraph) {
                        inText = true
                        if (!inRun) runBuf.clear()
                    }
                }
                XmlPullParser.TEXT -> if (inText && inParagraph) runBuf.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> when (parser.name) {
                    "a:t" -> {
                        if (inText && !inRun) {
                            val raw = runBuf.toString()
                            buf.append(
                                if (BijoyUnicodeConverter.looksLikeBijoyAnsi(raw)) BijoyUnicodeConverter.convertToUnicode(raw)
                                else raw
                            )
                            runBuf.clear()
                        }
                        inText = false
                    }
                    "a:rPr" -> inRPr = false
                    "a:r" -> {
                        if (inRun) {
                            val rawRun = runBuf.toString()
                            val useBijoy = runFontIsBijoy ?: BijoyUnicodeConverter.looksLikeBijoyAnsi(rawRun)
                            buf.append(if (useBijoy) BijoyUnicodeConverter.convertToUnicode(rawRun) else rawRun)
                            runBuf.clear()
                            inRun = false
                            runFontIsBijoy = null
                        }
                    }
                    "a:p" -> {
                        val txt = buf.toString().trim()
                        if (txt.isNotEmpty() && txt.toIntOrNull() == null) {
                            lines.add(txt)
                        }
                        inParagraph = false
                    }
                }
            }
            event = parser.next()
        }
        return lines.joinToString("\n")
    }

    fun parseLegacyPptBytes(title: String, bytes: ByteArray): ParsedDocument.PowerPointDocument {
        val chunks = extractReadableTextFromBinary(bytes)
        val slides = chunks.chunked(6).mapIndexed { index, group ->
            PptSlide(
                number = index + 1,
                title = group.firstOrNull() ?: "Slide ${index + 1}",
                bullets = group.drop(1)
            )
        }
        return ParsedDocument.PowerPointDocument(
            title = title,
            slides = slides,
            note = "Legacy .ppt binary format — displaying extracted slide text."
        )
    }
}
