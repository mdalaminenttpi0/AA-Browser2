package com.example.browser

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.util.Locale

object DocumentParser {

    fun detectDocumentKind(fileName: String?, mimeType: String?): DocumentKind {
        val ext = fileName
            ?.substringBefore('?')
            ?.substringBefore('#')
            ?.substringAfterLast('.', "")
            ?.lowercase(Locale.US)
            .orEmpty()
        val mime = mimeType?.lowercase(Locale.US).orEmpty()

        return when {
            ext == "pdf" || mime == "application/pdf" -> DocumentKind.PDF
            ext in setOf("doc", "docx", "docm", "rtf") ||
                mime.contains("wordprocessingml") ||
                mime == "application/msword" ||
                mime == "application/rtf" -> DocumentKind.WORD
            ext in setOf("xls", "xlsx", "xlsm", "csv", "tsv") ||
                mime.contains("spreadsheetml") ||
                mime == "application/vnd.ms-excel" ||
                mime == "text/csv" ||
                mime == "text/comma-separated-values" ||
                mime == "text/tab-separated-values" -> DocumentKind.EXCEL
            ext in setOf("ppt", "pptx", "pptm") ||
                mime.contains("presentationml") ||
                mime == "application/vnd.ms-powerpoint" -> DocumentKind.POWERPOINT
            else -> DocumentKind.UNKNOWN
        }
    }

    fun resolveDisplayName(context: Context, uri: Uri, fallback: String = "Document"): String {
        if (uri.scheme == "file") {
            val name = uri.lastPathSegment?.substringAfterLast('/')
            if (!name.isNullOrBlank()) return name
        }
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val valStr = cursor.getString(idx)
                        if (!valStr.isNullOrBlank()) return valStr
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: fallback
    }

    fun parseUri(
        context: Context,
        uri: Uri,
        mimeTypeHint: String? = null,
        nameHint: String? = null
    ): Result<ParsedDocument> = runCatching {
        val displayName = nameHint?.takeIf { it.isNotBlank() } ?: resolveDisplayName(context, uri)
        val mime = mimeTypeHint?.takeIf { it.isNotBlank() } ?: context.contentResolver.getType(uri)
        val kind = detectDocumentKind(displayName, mime)
        require(kind != DocumentKind.UNKNOWN) {
            "Unsupported document format ($displayName). Supported: PDF, Word, Excel, PowerPoint, CSV."
        }

        val cacheDir = File(context.cacheDir, "doc_reader").apply { mkdirs() }
        cacheDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(8)?.forEach {
            runCatching { it.delete() }
        }

        when (kind) {
            DocumentKind.PDF -> {
                val localFile = copyUriToDocumentCacheFile(context, uri, cacheDir, displayName)
                val pfd = ParcelFileDescriptor.open(localFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val pageCount = pfd.use { descriptor ->
                    PdfRenderer(descriptor).use { renderer -> renderer.pageCount }
                }
                require(pageCount > 0) { "This PDF has no readable pages." }
                ParsedDocument.PdfDocument(
                    title = displayName,
                    filePath = localFile.absolutePath,
                    pageCount = pageCount
                )
            }
            DocumentKind.WORD -> {
                val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
                openDocumentInputStream(context, uri).use { stream ->
                    if (ext == "docx" || ext == "docm" || mime?.contains("wordprocessingml") == true) {
                        parseDocxStream(displayName, stream)
                    } else if (ext == "rtf" || mime == "application/rtf") {
                        DocxRichParser.parseRtfDocument(displayName, stream.readBytes())
                    } else {
                        val raw = stream.readBytes()
                        when {
                            isDocumentZipHeader(raw) -> parseDocxStream(displayName, ByteArrayInputStream(raw))
                            isDocumentRtfHeader(raw) -> DocxRichParser.parseRtfDocument(displayName, raw)
                            else -> parseLegacyDocBytes(displayName, raw)
                        }
                    }
                }
            }
            DocumentKind.EXCEL -> {
                val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
                openDocumentInputStream(context, uri).use { stream ->
                    if (ext == "csv" || ext == "tsv" || mime?.contains("csv") == true || mime?.contains("tab-separated") == true) {
                        val text = SpreadsheetParser.decodeCsvOrTextBytes(stream.readBytes())
                        val sep = if (ext == "tsv" || mime?.contains("tab-separated") == true) '\t' else null
                        val rows = parseCsvText(text, forcedSeparator = sep)
                        ParsedDocument.ExcelDocument(
                            title = displayName,
                            sheets = listOf(ExcelSheet(name = "Sheet 1", rows = rows))
                        )
                    } else if (ext == "xlsx" || ext == "xlsm" || mime?.contains("spreadsheetml") == true) {
                        parseXlsxStream(displayName, stream)
                    } else {
                        val raw = stream.readBytes()
                        if (isDocumentZipHeader(raw)) {
                            parseXlsxStream(displayName, ByteArrayInputStream(raw))
                        } else {
                            SpreadsheetParser.parseLegacyXlsBytes(displayName, raw)
                        }
                    }
                }
            }
            DocumentKind.POWERPOINT -> {
                val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
                openDocumentInputStream(context, uri).use { stream ->
                    if (ext == "pptx" || ext == "pptm" || mime?.contains("presentationml") == true) {
                        parsePptxStream(displayName, stream)
                    } else {
                        val raw = stream.readBytes()
                        if (isDocumentZipHeader(raw)) {
                            parsePptxStream(displayName, ByteArrayInputStream(raw))
                        } else {
                            PresentationParser.parseLegacyPptBytes(displayName, raw)
                        }
                    }
                }
            }
            DocumentKind.UNKNOWN -> error("Unsupported document")
        }
    }

    fun parseDocxStream(title: String, input: InputStream): ParsedDocument.WordDocument {
        val entries = readDocumentZipEntries(input) { name ->
            name == "word/document.xml" ||
                name == "word/styles.xml" ||
                name == "word/numbering.xml" ||
                name == "word/_rels/document.xml.rels" ||
                name == "word/theme/theme1.xml" ||
                name.startsWith("word/media/")
        }
        return DocxRichParser.parseDocxEntries(title, entries)
    }

    private fun parseLegacyDocBytes(title: String, bytes: ByteArray): ParsedDocument.WordDocument {
        val extracted = extractReadableTextFromBinary(bytes)
        val blocks = extracted.map { line ->
            WordBlock.RichParagraph(runs = listOf(WordRun(text = line)))
        }
        return ParsedDocument.WordDocument(
            title = title,
            blocks = blocks,
            note = "Legacy .doc binary format — displaying extracted document text."
        )
    }

    fun parseXlsxStream(title: String, input: InputStream): ParsedDocument.ExcelDocument =
        SpreadsheetParser.parseXlsxStream(title, input)

    internal fun columnRefToIndex(cellRef: String): Int? =
        SpreadsheetParser.columnRefToIndex(cellRef)

    fun parseCsvText(text: String, forcedSeparator: Char? = null): List<List<String>> =
        SpreadsheetParser.parseCsvText(text, forcedSeparator)

    fun parsePptxStream(title: String, input: InputStream): ParsedDocument.PowerPointDocument =
        PresentationParser.parsePptxStream(title, input)
}
