package com.example.browser

import org.xmlpull.v1.XmlPullParser
import java.io.InputStream

internal object SpreadsheetParser {

    private data class SharedStringEntry(
        val text: String,
        val hasPreConvertedRuns: Boolean
    )

    fun parseXlsxStream(title: String, input: InputStream): ParsedDocument.ExcelDocument {
        val entries = readDocumentZipEntries(input) { name ->
            name == "xl/workbook.xml" ||
                name == "xl/_rels/workbook.xml.rels" ||
                name == "xl/sharedStrings.xml" ||
                name == "xl/styles.xml" ||
                (name.startsWith("xl/worksheets/") && name.endsWith(".xml"))
        }

        val bijoyStyleIndices = entries["xl/styles.xml"]?.let(::parseXlsxStylesBijoyXfSet) ?: emptySet()
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let(::parseSharedStrings) ?: emptyList()
        val relTargets = entries["xl/_rels/workbook.xml.rels"]?.let(::parseRelationships) ?: emptyMap()
        val sheetMeta = entries["xl/workbook.xml"]?.let(::parseWorkbookSheets) ?: emptyList()

        val sheets = mutableListOf<ExcelSheet>()
        if (sheetMeta.isNotEmpty()) {
            sheetMeta.forEach { (sheetName, rId) ->
                val relPath = relTargets[rId]?.let { target ->
                    val clean = target.removePrefix("/")
                    if (clean.startsWith("xl/")) clean else "xl/$clean"
                }
                val sheetBytes = relPath?.let { entries[it] }
                if (sheetBytes != null) {
                    val rows = parseWorksheetXml(sheetBytes, sharedStrings, bijoyStyleIndices)
                    sheets.add(ExcelSheet(name = sheetName, rows = rows))
                }
            }
        }

        if (sheets.isEmpty()) {
            entries.keys
                .filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
                .sorted()
                .forEachIndexed { idx, path ->
                    val rows = parseWorksheetXml(entries.getValue(path), sharedStrings, bijoyStyleIndices)
                    sheets.add(ExcelSheet(name = "Sheet ${idx + 1}", rows = rows))
                }
        }

        val note = if (sheets.isEmpty()) "No readable worksheets found in this Excel file." else null
        return ParsedDocument.ExcelDocument(title = title, sheets = sheets, note = note)
    }

    private fun parseXlsxStylesBijoyXfSet(bytes: ByteArray): Set<Int> {
        val fontIsBijoy = mutableListOf<Boolean>()
        val bijoyXfIndices = mutableSetOf<Int>()
        val parser = newDocumentXmlParser(bytes)

        var inFonts = false
        var inFont = false
        var currentFontBijoy = false
        var inCellXfs = false
        var xfIndex = 0

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "fonts" -> inFonts = true
                        "font" -> if (inFonts) {
                            inFont = true
                            currentFontBijoy = false
                        }
                        "name" -> if (inFont) {
                            val fontName = parser.getAttributeValue(null, "val")
                            if (BijoyUnicodeConverter.isBijoyFontName(fontName)) {
                                currentFontBijoy = true
                            }
                        }
                        "cellXfs" -> {
                            inCellXfs = true
                            xfIndex = 0
                        }
                        "xf" -> if (inCellXfs) {
                            val fontId = parser.getAttributeValue(null, "fontId")?.toIntOrNull()
                            if (fontId != null && fontId in fontIsBijoy.indices && fontIsBijoy[fontId]) {
                                bijoyXfIndices.add(xfIndex)
                            }
                            xfIndex++
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "font" -> if (inFont) {
                            fontIsBijoy.add(currentFontBijoy)
                            inFont = false
                        }
                        "fonts" -> inFonts = false
                        "cellXfs" -> inCellXfs = false
                    }
                }
            }
            event = parser.next()
        }
        return bijoyXfIndices
    }

    private fun parseSharedStrings(bytes: ByteArray): List<SharedStringEntry> {
        val list = mutableListOf<SharedStringEntry>()
        val parser = newDocumentXmlParser(bytes)
        var inSi = false
        var inRichRun = false
        var runIsBijoy = false
        var siHadBijoyRun = false
        var inText = false
        val siBuf = StringBuilder()
        val runBuf = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "si" -> {
                            inSi = true
                            inRichRun = false
                            runIsBijoy = false
                            siHadBijoyRun = false
                            siBuf.clear()
                            runBuf.clear()
                        }
                        "r" -> if (inSi) {
                            inRichRun = true
                            runIsBijoy = false
                            runBuf.clear()
                        }
                        "rFont" -> if (inSi && inRichRun) {
                            val fontName = parser.getAttributeValue(null, "val")
                            if (BijoyUnicodeConverter.isBijoyFontName(fontName)) {
                                runIsBijoy = true
                            }
                        }
                        "t" -> if (inSi) {
                            inText = true
                            if (!inRichRun) runBuf.clear()
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText) runBuf.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "t" -> {
                            if (inText && !inRichRun) {
                                siBuf.append(runBuf.toString())
                                runBuf.clear()
                            }
                            inText = false
                        }
                        "r" -> {
                            if (inSi && inRichRun) {
                                val rawRun = runBuf.toString()
                                if (runIsBijoy) {
                                    siHadBijoyRun = true
                                    siBuf.append(BijoyUnicodeConverter.convertToUnicode(rawRun))
                                } else {
                                    siBuf.append(rawRun)
                                }
                                runBuf.clear()
                                inRichRun = false
                                runIsBijoy = false
                            }
                        }
                        "si" -> {
                            if (inSi) {
                                list.add(
                                    SharedStringEntry(
                                        text = siBuf.toString(),
                                        hasPreConvertedRuns = siHadBijoyRun
                                    )
                                )
                            }
                            inSi = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseRelationships(bytes: ByteArray): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val parser = newDocumentXmlParser(bytes)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "Relationship") {
                val id = parser.getAttributeValue(null, "Id").orEmpty()
                val target = parser.getAttributeValue(null, "Target").orEmpty()
                if (id.isNotBlank() && target.isNotBlank()) {
                    map[id] = target
                }
            }
            event = parser.next()
        }
        return map
    }

    private fun parseWorkbookSheets(bytes: ByteArray): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        val parser = newDocumentXmlParser(bytes)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                val name = parser.getAttributeValue(null, "name") ?: "Sheet ${result.size + 1}"
                val rId = parser.getAttributeValue(null, "r:id")
                    ?: parser.getAttributeValue(null, "id")
                    ?: ""
                result.add(name to rId)
            }
            event = parser.next()
        }
        return result
    }

    private fun parseWorksheetXml(
        bytes: ByteArray,
        sharedStrings: List<SharedStringEntry>,
        bijoyStyleIndices: Set<Int>
    ): List<List<String>> {
        val rawRows = mutableListOf<Map<Int, String>>()
        var maxCol = 0
        val parser = newDocumentXmlParser(bytes)

        var inRow = false
        var currentRow = mutableMapOf<Int, String>()
        var currentColIdx = 0
        var cellType = ""
        var cellStyleIsBijoy = false
        var inVal = false
        var inInlineText = false
        val valBuf = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> {
                            inRow = true
                            currentRow = mutableMapOf()
                        }
                        "c" -> {
                            if (inRow) {
                                val ref = parser.getAttributeValue(null, "r").orEmpty()
                                currentColIdx = columnRefToIndex(ref) ?: currentRow.size
                                cellType = parser.getAttributeValue(null, "t").orEmpty()
                                val styleIdx = parser.getAttributeValue(null, "s")?.toIntOrNull()
                                cellStyleIsBijoy = styleIdx != null && styleIdx in bijoyStyleIndices
                                valBuf.clear()
                            }
                        }
                        "v" -> inVal = true
                        "t" -> inInlineText = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inVal || inInlineText) {
                        valBuf.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "v" -> inVal = false
                        "t" -> inInlineText = false
                        "c" -> {
                            if (inRow) {
                                val raw = valBuf.toString()
                                val resolved = when (cellType) {
                                    "s" -> {
                                        val idx = raw.trim().toIntOrNull()
                                        if (idx != null && idx in sharedStrings.indices) {
                                            val entry = sharedStrings[idx]
                                            if (entry.hasPreConvertedRuns) {
                                                entry.text
                                            } else if (cellStyleIsBijoy || BijoyUnicodeConverter.looksLikeBijoyAnsi(entry.text)) {
                                                BijoyUnicodeConverter.convertToUnicode(entry.text)
                                            } else {
                                                entry.text
                                            }
                                        } else {
                                            raw
                                        }
                                    }
                                    "b" -> if (raw.trim() == "1") "TRUE" else "FALSE"
                                    "inlineStr", "str" -> {
                                        if (cellStyleIsBijoy || BijoyUnicodeConverter.looksLikeBijoyAnsi(raw)) {
                                            BijoyUnicodeConverter.convertToUnicode(raw)
                                        } else {
                                            raw
                                        }
                                    }
                                    else -> {
                                        if (cellStyleIsBijoy && raw.isNotBlank()) {
                                            BijoyUnicodeConverter.convertToUnicode(raw)
                                        } else {
                                            raw
                                        }
                                    }
                                }
                                if (resolved.isNotEmpty()) {
                                    currentRow[currentColIdx] = resolved
                                    if (currentColIdx + 1 > maxCol) maxCol = currentColIdx + 1
                                }
                            }
                        }
                        "row" -> {
                            if (inRow && currentRow.isNotEmpty() && rawRows.size < 2000) {
                                rawRows.add(currentRow)
                            }
                            inRow = false
                        }
                    }
                }
            }
            event = parser.next()
        }

        val cappedCols = maxCol.coerceAtMost(80)
        return rawRows.map { rowMap ->
            List(cappedCols) { col -> rowMap[col].orEmpty() }
        }
    }

    fun columnRefToIndex(cellRef: String): Int? {
        if (cellRef.isBlank()) return null
        var acc = 0
        var hasLetters = false
        for (ch in cellRef) {
            if (ch in 'A'..'Z') {
                hasLetters = true
                acc = acc * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                hasLetters = true
                acc = acc * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return if (hasLetters && acc > 0) acc - 1 else null
    }

    fun decodeCsvOrTextBytes(bytes: ByteArray): String {
        val utf8 = String(bytes, Charsets.UTF_8)
        if (!utf8.contains('\uFFFD')) return utf8
        return buildString(bytes.size) {
            for (b in bytes) {
                append(BijoyUnicodeConverter.decodeCp1252Byte(b.toInt()))
            }
        }
    }

    fun parseCsvText(text: String, forcedSeparator: Char? = null): List<List<String>> {
        val clean = BijoyUnicodeConverter.repairCp1252ControlChars(text.removePrefix("\uFEFF"))
        if (clean.isBlank()) return emptyList()

        val firstLine = clean.lineSequence().firstOrNull().orEmpty()
        val sep = forcedSeparator ?: when {
            firstLine.count { it == '\t' } > firstLine.count { it == ',' } -> '\t'
            firstLine.count { it == ';' } > firstLine.count { it == ',' } -> ';'
            else -> ','
        }

        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0

        fun normalizeCsvCell(rawCell: String): String {
            val trimmed = rawCell.trim()
            return if (BijoyUnicodeConverter.looksLikeBijoyAnsi(trimmed)) {
                BijoyUnicodeConverter.convertToUnicode(trimmed)
            } else {
                trimmed
            }
        }

        while (i < clean.length) {
            val c = clean[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < clean.length && clean[i + 1] == '"') {
                            field.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        field.append(c)
                    }
                }
                c == '"' -> inQuotes = true
                c == sep -> {
                    row.add(normalizeCsvCell(field.toString()))
                    field.clear()
                }
                c == '\r' -> Unit
                c == '\n' -> {
                    row.add(normalizeCsvCell(field.toString()))
                    field.clear()
                    if (row.any { it.isNotEmpty() }) {
                        rows.add(row)
                    }
                    row = mutableListOf()
                }
                else -> field.append(c)
            }
            i++
        }
        row.add(normalizeCsvCell(field.toString()))
        if (row.any { it.isNotEmpty() }) {
            rows.add(row)
        }
        val maxCols = (rows.maxOfOrNull { it.size } ?: 0).coerceAtMost(80)
        return rows.take(2000).map { r -> List(maxCols) { idx -> r.getOrElse(idx) { "" } } }
    }

    fun parseLegacyXlsBytes(title: String, bytes: ByteArray): ParsedDocument.ExcelDocument {
        val lines = extractReadableTextFromBinary(bytes)
        val rows = lines.map { line ->
            if (line.contains('\t')) line.split('\t') else listOf(line)
        }
        val maxCols = (rows.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
        val normalized = rows.map { r -> List(maxCols) { idx -> r.getOrElse(idx) { "" } } }
        return ParsedDocument.ExcelDocument(
            title = title,
            sheets = listOf(ExcelSheet(name = "Extracted Data", rows = normalized)),
            note = "Legacy .xls binary format — displaying extracted cell strings."
        )
    }
}
