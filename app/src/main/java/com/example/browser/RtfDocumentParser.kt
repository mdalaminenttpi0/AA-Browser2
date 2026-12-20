package com.example.browser

internal object RtfDocumentParser {

    fun parseRtfDocument(title: String, rtfBytes: ByteArray): ParsedDocument.WordDocument {
        val rtf = String(rtfBytes, Charsets.ISO_8859_1)
        val blocks = mutableListOf<WordBlock>()

        data class RtfState(
            var bold: Boolean = false,
            var italic: Boolean = false,
            var underline: Boolean = false,
            var strike: Boolean = false,
            var align: WordTextAlign = WordTextAlign.START,
            var fontSizeSp: Float? = null,
            var fontIndex: Int? = null,
            var inFontTable: Boolean = false,
            var skipGroup: Boolean = false,
            var ucSkip: Int = 1
        ) {
            fun clone() = copy()
        }

        val bijoyFontIds = hashSetOf<Int>()
        val fontNameBuf = StringBuilder()
        var currentTableFontId: Int? = null

        val stack = ArrayDeque<RtfState>()
        var state = RtfState()
        var currentRuns = mutableListOf<WordRun>()
        val textBuf = StringBuilder()

        fun registerPendingTableFont() {
            val fid = currentTableFontId
            val name = fontNameBuf.toString().trim().trimEnd(';').trim()
            if (fid != null && name.isNotEmpty() && BijoyUnicodeConverter.isBijoyFontName(name)) {
                bijoyFontIds.add(fid)
            }
            fontNameBuf.clear()
        }

        fun flushRtfRun() {
            if (textBuf.isEmpty()) return
            val raw = textBuf.toString()
            val isBijoy = (state.fontIndex != null && state.fontIndex in bijoyFontIds) ||
                BijoyUnicodeConverter.looksLikeBijoyAnsi(raw)
            val text = if (isBijoy) BijoyUnicodeConverter.convertToUnicode(raw) else raw
            currentRuns.add(
                WordRun(
                    text = text,
                    isBold = state.bold,
                    isItalic = state.italic,
                    isUnderline = state.underline,
                    isStrikethrough = state.strike,
                    fontSizeSp = state.fontSizeSp
                )
            )
            textBuf.clear()
        }

        fun flushRtfParagraph() {
            flushRtfRun()
            val merged = coalesceWordRuns(currentRuns)
            if (merged.any { it.text.isNotBlank() }) {
                blocks.add(
                    WordBlock.RichParagraph(
                        runs = merged,
                        format = WordParagraphFormat(align = state.align)
                    )
                )
            }
            currentRuns = mutableListOf()
        }

        val skippableDestinations = setOf(
            "colortbl", "stylesheet", "info", "pict", "object",
            "header", "footer", "headerl", "headerr", "headerf", "footerl", "footerr", "footerf",
            "themedata", "colorschememapping", "latentstyles", "datastore", "xmlnstbl", "panose", "falt"
        )

        var i = 0
        var skipFallbackChars = 0
        while (i < rtf.length) {
            val ch = rtf[i]
            when (ch) {
                '{' -> {
                    flushRtfRun()
                    stack.addLast(state.clone())
                    i++
                }
                '}' -> {
                    if (state.inFontTable) {
                        registerPendingTableFont()
                        currentTableFontId = null
                    } else {
                        flushRtfRun()
                    }
                    if (stack.isNotEmpty()) {
                        state = stack.removeLast()
                    }
                    i++
                }
                '\\' -> {
                    if (i + 1 >= rtf.length) break
                    val next = rtf[i + 1]
                    when {
                        next == '\\' || next == '{' || next == '}' -> {
                            if (state.inFontTable && !state.skipGroup) {
                                fontNameBuf.append(next)
                            } else if (!state.skipGroup) {
                                if (skipFallbackChars > 0) skipFallbackChars-- else textBuf.append(next)
                            }
                            i += 2
                        }
                        next == '~' -> {
                            if (!state.skipGroup && !state.inFontTable) textBuf.append('\u00A0')
                            i += 2
                        }
                        next == '-' || next == '_' -> {
                            if (!state.skipGroup && !state.inFontTable && next == '_') textBuf.append('-')
                            i += 2
                        }
                        next == '*' -> {
                            state.skipGroup = true
                            i += 2
                        }
                        next == '\'' && i + 3 < rtf.length -> {
                            val hex = rtf.substring(i + 2, i + 4).toIntOrNull(16)
                            if (!state.skipGroup && !state.inFontTable && hex != null) {
                                if (skipFallbackChars > 0) {
                                    skipFallbackChars--
                                } else {
                                    textBuf.append(BijoyUnicodeConverter.decodeCp1252Byte(hex))
                                }
                            }
                            i += 4
                        }
                        next.isLetter() -> {
                            var j = i + 1
                            while (j < rtf.length && rtf[j].isLetter()) j++
                            val word = rtf.substring(i + 1, j)
                            var param: Int? = null
                            if (j < rtf.length && (rtf[j] == '-' || rtf[j].isDigit())) {
                                val pStart = j
                                if (rtf[j] == '-') j++
                                while (j < rtf.length && rtf[j].isDigit()) j++
                                param = rtf.substring(pStart, j).toIntOrNull()
                            }
                            if (j < rtf.length && rtf[j] == ' ') j++

                            if (word == "fonttbl") {
                                state.inFontTable = true
                                fontNameBuf.clear()
                                currentTableFontId = null
                            } else if (word in skippableDestinations) {
                                state.skipGroup = true
                            } else if (state.inFontTable && !state.skipGroup) {
                                if (word == "f" && param != null) {
                                    registerPendingTableFont()
                                    currentTableFontId = param
                                }
                            } else if (!state.skipGroup) {
                                when (word) {
                                    "par", "line" -> flushRtfParagraph()
                                    "tab" -> textBuf.append("    ")
                                    "f" -> if (param != null) {
                                        flushRtfRun()
                                        state.fontIndex = param
                                    }
                                    "b" -> {
                                        flushRtfRun()
                                        state.bold = param != 0
                                    }
                                    "i" -> {
                                        flushRtfRun()
                                        state.italic = param != 0
                                    }
                                    "ul" -> {
                                        flushRtfRun()
                                        state.underline = param != 0
                                    }
                                    "ulnone" -> {
                                        flushRtfRun()
                                        state.underline = false
                                    }
                                    "strike" -> {
                                        flushRtfRun()
                                        state.strike = param != 0
                                    }
                                    "fs" -> if (param != null && param > 0) {
                                        flushRtfRun()
                                        state.fontSizeSp = (param / 2f).coerceIn(8f, 44f)
                                    }
                                    "qc" -> state.align = WordTextAlign.CENTER
                                    "qr" -> state.align = WordTextAlign.END
                                    "qj" -> state.align = WordTextAlign.JUSTIFY
                                    "ql" -> state.align = WordTextAlign.START
                                    "pard" -> {
                                        flushRtfRun()
                                        state.align = WordTextAlign.START
                                        state.bold = false
                                        state.italic = false
                                        state.underline = false
                                        state.strike = false
                                    }
                                    "uc" -> if (param != null) state.ucSkip = param.coerceIn(0, 6)
                                    "u" -> if (param != null) {
                                        val code = if (param < 0) param + 65536 else param
                                        textBuf.append(code.toChar())
                                        skipFallbackChars = state.ucSkip
                                    }
                                }
                            }
                            i = j
                        }
                        else -> i += 2
                    }
                }
                '\r', '\n' -> i++
                else -> {
                    if (state.inFontTable && !state.skipGroup) {
                        if (ch == ';') {
                            registerPendingTableFont()
                            currentTableFontId = null
                        } else {
                            fontNameBuf.append(ch)
                        }
                    } else if (!state.skipGroup) {
                        if (skipFallbackChars > 0) skipFallbackChars-- else textBuf.append(ch)
                    }
                    i++
                }
            }
        }
        flushRtfParagraph()

        val note = if (blocks.isEmpty()) "No readable content found in this RTF document." else null
        return ParsedDocument.WordDocument(title = title, blocks = blocks, note = note)
    }
}
