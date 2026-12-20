package com.example.browser

data class WordSearchMatch(
    val blockIndex: Int,
    val matchCount: Int
)

data class ExcelSearchMatch(
    val sheetIndex: Int,
    val rowIndex: Int,
    val colIndex: Int,
    val cellRef: String
)

data class PptSearchMatch(
    val slideIndex: Int,
    val slideNumber: Int,
    val matchCount: Int
)

object DocumentSearchHelper {

    fun countOccurrences(text: String, query: String): Int {
        if (query.isBlank() || text.isEmpty()) return 0
        var count = 0
        var start = 0
        while (start < text.length) {
            val idx = text.indexOf(query, startIndex = start, ignoreCase = true)
            if (idx < 0) break
            count++
            start = idx + query.length
        }
        return count
    }

    fun indexToExcelColName(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.insert(0, ('A' + (n % 26)))
            n = (n / 26) - 1
        }
        return sb.toString()
    }

    fun findWordMatches(blocks: List<WordBlock>, query: String): List<WordSearchMatch> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val matches = mutableListOf<WordSearchMatch>()
        blocks.forEachIndexed { index, block ->
            val hits = when (block) {
                is WordBlock.RichParagraph -> countOccurrences(block.plainText, trimmed)
                is WordBlock.Table -> block.rows.sumOf { row ->
                    row.cells.sumOf { cell -> countOccurrences(cell.plainText, trimmed) }
                }
                is WordBlock.ImageBlock -> countOccurrences(block.altText, trimmed)
                is WordBlock.PageBreak -> 0
            }
            if (hits > 0) {
                matches.add(WordSearchMatch(blockIndex = index, matchCount = hits))
            }
        }
        return matches
    }

    fun findExcelMatches(sheets: List<ExcelSheet>, query: String): List<ExcelSearchMatch> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val matches = mutableListOf<ExcelSearchMatch>()
        sheets.forEachIndexed { sheetIdx, sheet ->
            sheet.rows.forEachIndexed { rowIdx, row ->
                row.forEachIndexed { colIdx, cellValue ->
                    if (cellValue.contains(trimmed, ignoreCase = true)) {
                        matches.add(
                            ExcelSearchMatch(
                                sheetIndex = sheetIdx,
                                rowIndex = rowIdx,
                                colIndex = colIdx,
                                cellRef = "${indexToExcelColName(colIdx)}${rowIdx + 1}"
                            )
                        )
                    }
                }
            }
        }
        return matches
    }

    fun findPowerPointMatches(slides: List<PptSlide>, query: String): List<PptSearchMatch> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val matches = mutableListOf<PptSearchMatch>()
        slides.forEachIndexed { slideIdx, slide ->
            var totalHits = countOccurrences(slide.title, trimmed)
            totalHits += slide.bullets.sumOf { countOccurrences(it, trimmed) }
            totalHits += slide.tables.sumOf { table ->
                table.sumOf { row -> row.sumOf { cell -> countOccurrences(cell, trimmed) } }
            }
            totalHits += countOccurrences(slide.notes, trimmed)
            if (totalHits > 0) {
                matches.add(
                    PptSearchMatch(
                        slideIndex = slideIdx,
                        slideNumber = slide.number,
                        matchCount = totalHits
                    )
                )
            }
        }
        return matches
    }
}
