package com.example.browser

import android.net.Uri

enum class DocumentKind(val badge: String, val label: String) {
    PDF("PDF", "PDF Document"),
    WORD("DOC", "Word Document"),
    EXCEL("XLS", "Excel Spreadsheet"),
    POWERPOINT("PPT", "PowerPoint Presentation"),
    UNKNOWN("FILE", "Document")
}

data class ExcelSheet(
    val name: String,
    val rows: List<List<String>>
)

data class PptSlide(
    val number: Int,
    val title: String,
    val bullets: List<String>,
    val tables: List<List<List<String>>> = emptyList(),
    val notes: String = ""
)

sealed interface ParsedDocument {
    val title: String
    val kind: DocumentKind

    data class PdfDocument(
        override val title: String,
        val filePath: String,
        val pageCount: Int
    ) : ParsedDocument {
        override val kind: DocumentKind = DocumentKind.PDF
    }

    data class WordDocument(
        override val title: String,
        val blocks: List<WordBlock>,
        val note: String? = null
    ) : ParsedDocument {
        override val kind: DocumentKind = DocumentKind.WORD
    }

    data class ExcelDocument(
        override val title: String,
        val sheets: List<ExcelSheet>,
        val note: String? = null
    ) : ParsedDocument {
        override val kind: DocumentKind = DocumentKind.EXCEL
    }

    data class PowerPointDocument(
        override val title: String,
        val slides: List<PptSlide>,
        val note: String? = null
    ) : ParsedDocument {
        override val kind: DocumentKind = DocumentKind.POWERPOINT
    }
}

sealed interface DocumentReaderState {
    data object Idle : DocumentReaderState
    data class Loading(val title: String) : DocumentReaderState
    data class Ready(
        val document: ParsedDocument,
        val sourceUri: Uri,
        val mimeType: String
    ) : DocumentReaderState
    data class Error(
        val title: String,
        val message: String,
        val sourceUri: Uri?,
        val mimeType: String?
    ) : DocumentReaderState
}
