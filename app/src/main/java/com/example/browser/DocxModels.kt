package com.example.browser

enum class WordTextAlign {
    START, CENTER, END, JUSTIFY
}

enum class WordVerticalAlign {
    BASELINE, SUPERSCRIPT, SUBSCRIPT
}

data class WordRun(
    val text: String,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val isStrikethrough: Boolean = false,
    val fontSizeSp: Float? = null,
    val colorArgb: Long? = null,
    val highlightArgb: Long? = null,
    val verticalAlign: WordVerticalAlign = WordVerticalAlign.BASELINE,
    val isMonospace: Boolean = false,
    val isSerif: Boolean = false,
    val linkUrl: String? = null
)

data class WordParagraphFormat(
    val align: WordTextAlign = WordTextAlign.START,
    val leftIndentDp: Float = 0f,
    val firstLineIndentDp: Float = 0f,
    val spaceBeforeDp: Float = 0f,
    val spaceAfterDp: Float = 6f,
    val lineSpacingMultiplier: Float = 1.32f,
    val shadingArgb: Long? = null,
    val hasLeftBorder: Boolean = false,
    val leftBorderColorArgb: Long? = null,
    val hasBottomBorder: Boolean = false
)

data class WordTableCell(
    val paragraphs: List<WordBlock.RichParagraph>,
    val colSpan: Int = 1,
    val vMergeContinue: Boolean = false,
    val widthWeight: Float? = null,
    val shadingArgb: Long? = null,
    val verticalCenter: Boolean = false,
    val hasBorders: Boolean = true
) {
    val plainText: String
        get() = paragraphs.joinToString("\n") { it.plainText }.trim()
}

data class WordTableRow(
    val cells: List<WordTableCell>,
    val isHeader: Boolean = false
)

sealed interface WordBlock {
    data class RichParagraph(
        val runs: List<WordRun>,
        val headingLevel: Int = 0,
        val listMarker: String? = null,
        val listLevel: Int = 0,
        val format: WordParagraphFormat = WordParagraphFormat()
    ) : WordBlock {
        val plainText: String
            get() = buildString {
                if (!listMarker.isNullOrBlank()) {
                    append(listMarker)
                    append(' ')
                }
                runs.forEach { append(it.text) }
            }
    }

    data class Table(
        val rows: List<WordTableRow>,
        val columnWidths: List<Float> = emptyList(),
        val hasBorders: Boolean = true
    ) : WordBlock

    data class ImageBlock(
        val bytes: ByteArray,
        val widthDp: Float?,
        val heightDp: Float?,
        val align: WordTextAlign = WordTextAlign.CENTER,
        val altText: String = ""
    ) : WordBlock {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ImageBlock) return false
            return bytes.contentEquals(other.bytes) &&
                widthDp == other.widthDp &&
                heightDp == other.heightDp &&
                align == other.align &&
                altText == other.altText
        }

        override fun hashCode(): Int {
            var result = bytes.contentHashCode()
            result = 31 * result + (widthDp?.hashCode() ?: 0)
            result = 31 * result + (heightDp?.hashCode() ?: 0)
            result = 31 * result + align.hashCode()
            result = 31 * result + altText.hashCode()
            return result
        }
    }

    data class PageBreak(val pageNumber: Int) : WordBlock
}

internal data class RunStyleProps(
    var bold: Boolean? = null,
    var italic: Boolean? = null,
    var underline: Boolean? = null,
    var strike: Boolean? = null,
    var caps: Boolean? = null,
    var fontSizeSp: Float? = null,
    var colorArgb: Long? = null,
    var highlightArgb: Long? = null,
    var verticalAlign: WordVerticalAlign? = null,
    var isMonospace: Boolean? = null,
    var isSerif: Boolean? = null,
    var isBijoyFont: Boolean? = null
) {
    fun copy(): RunStyleProps = RunStyleProps(
        bold, italic, underline, strike, caps, fontSizeSp,
        colorArgb, highlightArgb, verticalAlign, isMonospace, isSerif, isBijoyFont
    )

    fun overlayFrom(child: RunStyleProps) {
        child.bold?.let { bold = it }
        child.italic?.let { italic = it }
        child.underline?.let { underline = it }
        child.strike?.let { strike = it }
        child.caps?.let { caps = it }
        child.fontSizeSp?.let { fontSizeSp = it }
        child.colorArgb?.let { colorArgb = it }
        child.highlightArgb?.let { highlightArgb = it }
        child.verticalAlign?.let { verticalAlign = it }
        child.isMonospace?.let { isMonospace = it }
        child.isSerif?.let { isSerif = it }
        child.isBijoyFont?.let { isBijoyFont = it }
    }
}

internal data class ParaStyleProps(
    var align: WordTextAlign? = null,
    var leftIndentDp: Float? = null,
    var firstLineIndentDp: Float? = null,
    var spaceBeforeDp: Float? = null,
    var spaceAfterDp: Float? = null,
    var lineSpacingMult: Float? = null,
    var shadingArgb: Long? = null,
    var hasLeftBorder: Boolean? = null,
    var leftBorderColorArgb: Long? = null,
    var hasBottomBorder: Boolean? = null,
    var numId: String? = null,
    var ilvl: Int? = null,
    var outlineLvl: Int? = null,
    var pageBreakBefore: Boolean? = null
) {
    fun copy(): ParaStyleProps = ParaStyleProps(
        align, leftIndentDp, firstLineIndentDp, spaceBeforeDp, spaceAfterDp,
        lineSpacingMult, shadingArgb, hasLeftBorder, leftBorderColorArgb,
        hasBottomBorder, numId, ilvl, outlineLvl, pageBreakBefore
    )

    fun overlayFrom(child: ParaStyleProps) {
        child.align?.let { align = it }
        child.leftIndentDp?.let { leftIndentDp = it }
        child.firstLineIndentDp?.let { firstLineIndentDp = it }
        child.spaceBeforeDp?.let { spaceBeforeDp = it }
        child.spaceAfterDp?.let { spaceAfterDp = it }
        child.lineSpacingMult?.let { lineSpacingMult = it }
        child.shadingArgb?.let { shadingArgb = it }
        child.hasLeftBorder?.let { hasLeftBorder = it }
        child.leftBorderColorArgb?.let { leftBorderColorArgb = it }
        child.hasBottomBorder?.let { hasBottomBorder = it }
        child.numId?.let { numId = it }
        child.ilvl?.let { ilvl = it }
        child.outlineLvl?.let { outlineLvl = it }
        child.pageBreakBefore?.let { pageBreakBefore = it }
    }
}

internal data class WordStyleDef(
    val id: String,
    val type: String,
    val name: String,
    val basedOn: String?,
    val paraProps: ParaStyleProps,
    val runProps: RunStyleProps
)

internal data class NumberLevelDef(
    val level: Int,
    val numFmt: String,
    val lvlText: String,
    val start: Int,
    val leftIndentDp: Float?
)

internal data class RelTarget(
    val target: String,
    val type: String,
    val external: Boolean
)

internal data class StylesBundle(
    val defaultPara: ParaStyleProps,
    val defaultRun: RunStyleProps,
    val styles: Map<String, WordStyleDef>
)
