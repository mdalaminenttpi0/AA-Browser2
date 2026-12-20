package com.example.browser

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.Reader
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

internal fun newDocxXmlParser(bytes: ByteArray): XmlPullParser {
    return try {
        XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }.newPullParser().apply {
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }
    } catch (_: Throwable) {
        DocxDomXmlPullParser(bytes)
    }
}

private class DocxDomXmlPullParser(bytes: ByteArray) : XmlPullParser {
    private sealed interface Event {
        data object StartDocument : Event
        data class StartTag(val tagName: String, val attrs: List<Pair<String, String>>) : Event
        data class Text(val content: String) : Event
        data class EndTag(val tagName: String) : Event
        data object EndDocument : Event
    }

    private val events: List<Event>
    private var cursor = 0

    init {
        val dbf = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val doc = dbf.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
        val out = ArrayList<Event>(128)
        out.add(Event.StartDocument)
        doc.documentElement?.let { emitElement(it, out) }
        out.add(Event.EndDocument)
        events = out
    }

    private fun emitElement(el: Element, out: MutableList<Event>) {
        val attrMap = el.attributes
        val attrs = ArrayList<Pair<String, String>>(attrMap.length)
        for (i in 0 until attrMap.length) {
            val item = attrMap.item(i)
            attrs.add(item.nodeName to item.nodeValue.orEmpty())
        }
        out.add(Event.StartTag(el.nodeName, attrs))
        var child: Node? = el.firstChild
        while (child != null) {
            when (child.nodeType) {
                Node.ELEMENT_NODE -> emitElement(child as Element, out)
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    val txt = child.nodeValue.orEmpty()
                    if (txt.isNotEmpty()) out.add(Event.Text(txt))
                }
            }
            child = child.nextSibling
        }
        out.add(Event.EndTag(el.nodeName))
    }

    override fun getEventType(): Int = when (events[cursor]) {
        Event.StartDocument -> XmlPullParser.START_DOCUMENT
        is Event.StartTag -> XmlPullParser.START_TAG
        is Event.Text -> XmlPullParser.TEXT
        is Event.EndTag -> XmlPullParser.END_TAG
        Event.EndDocument -> XmlPullParser.END_DOCUMENT
    }

    override fun next(): Int {
        if (cursor < events.lastIndex) cursor++
        return eventType
    }

    override fun nextToken(): Int = next()

    override fun getName(): String? = when (val ev = events[cursor]) {
        is Event.StartTag -> ev.tagName
        is Event.EndTag -> ev.tagName
        else -> null
    }

    override fun getText(): String? = (events[cursor] as? Event.Text)?.content

    override fun getAttributeCount(): Int =
        (events[cursor] as? Event.StartTag)?.attrs?.size ?: -1

    override fun getAttributeName(index: Int): String =
        (events[cursor] as? Event.StartTag)?.attrs?.getOrNull(index)?.first.orEmpty()

    override fun getAttributeValue(index: Int): String =
        (events[cursor] as? Event.StartTag)?.attrs?.getOrNull(index)?.second.orEmpty()

    override fun getAttributeValue(namespace: String?, name: String?): String? {
        val tag = events[cursor] as? Event.StartTag ?: return null
        if (name == null) return null
        return tag.attrs.firstOrNull { it.first == name }?.second
    }

    override fun setFeature(name: String?, state: Boolean) {}
    override fun getFeature(name: String?): Boolean = false
    override fun setProperty(name: String?, value: Any?) {}
    override fun getProperty(name: String?): Any? = null
    override fun setInput(reader: Reader?) {}
    override fun setInput(inputStream: InputStream?, inputEncoding: String?) {}
    override fun getInputEncoding(): String? = "UTF-8"
    override fun defineEntityReplacementText(entityName: String?, replacementText: String?) {}
    override fun getNamespaceCount(depth: Int): Int = 0
    override fun getNamespacePrefix(pos: Int): String? = null
    override fun getNamespaceUri(pos: Int): String? = null
    override fun getNamespace(prefix: String?): String? = null
    override fun getDepth(): Int = 0
    override fun getPositionDescription(): String = ""
    override fun getLineNumber(): Int = 0
    override fun getColumnNumber(): Int = 0
    override fun isWhitespace(): Boolean = text?.isBlank() == true
    override fun getTextCharacters(holderForStartAndLength: IntArray?): CharArray? = null
    override fun getNamespace(): String = ""
    override fun getPrefix(): String? = null
    override fun isEmptyElementTag(): Boolean = false
    override fun getAttributeNamespace(index: Int): String = ""
    override fun getAttributePrefix(index: Int): String? = null
    override fun getAttributeType(index: Int): String = "CDATA"
    override fun isAttributeDefault(index: Int): Boolean = false
    override fun require(type: Int, namespace: String?, name: String?) {}
    override fun nextText(): String = ""
    override fun nextTag(): Int = next()
}

internal fun XmlPullParser.docxLocalTag(): String = name?.substringAfter(':').orEmpty()

internal fun XmlPullParser.docxAttr(localName: String): String? {
    getAttributeValue(null, "w:$localName")?.let { return it }
    getAttributeValue(null, "r:$localName")?.let { return it }
    getAttributeValue(null, localName)?.let { return it }
    for (i in 0 until attributeCount) {
        if (getAttributeName(i).substringAfter(':') == localName) {
            return getAttributeValue(i)
        }
    }
    return null
}

internal fun detectDocxHeadingLevel(styleId: String, styleName: String, outlineLvl: Int?): Int {
    val combined = "$styleId $styleName".lowercase(Locale.US)
    return when {
        combined.contains("title") && !combined.contains("subtitle") -> 1
        combined.contains("subtitle") -> 2
        combined.contains("heading1") || combined.contains("heading 1") || styleId == "1" -> 1
        combined.contains("heading2") || combined.contains("heading 2") || styleId == "2" -> 2
        combined.contains("heading3") || combined.contains("heading 3") || styleId == "3" -> 3
        combined.contains("heading4") || combined.contains("heading 4") || styleId == "4" -> 4
        combined.contains("heading") -> 3
        outlineLvl != null && outlineLvl in 0..3 -> outlineLvl + 1
        else -> 0
    }
}

internal fun coalesceWordRuns(runs: List<WordRun>): List<WordRun> {
    if (runs.size <= 1) return runs.toList()
    val out = mutableListOf<WordRun>()
    for (run in runs) {
        if (run.text.isEmpty()) continue
        val prev = out.lastOrNull()
        if (prev != null &&
            prev.isBold == run.isBold &&
            prev.isItalic == run.isItalic &&
            prev.isUnderline == run.isUnderline &&
            prev.isStrikethrough == run.isStrikethrough &&
            prev.fontSizeSp == run.fontSizeSp &&
            prev.colorArgb == run.colorArgb &&
            prev.highlightArgb == run.highlightArgb &&
            prev.verticalAlign == run.verticalAlign &&
            prev.isMonospace == run.isMonospace &&
            prev.isSerif == run.isSerif &&
            prev.linkUrl == run.linkUrl
        ) {
            out[out.lastIndex] = prev.copy(text = prev.text + run.text)
        } else {
            out.add(run)
        }
    }
    return out
}

internal fun normalizeDocxColumnWidths(
    gridWeights: List<Float>,
    rows: List<WordTableRow>
): List<Float> {
    val maxCols = maxOf(
        gridWeights.size,
        rows.maxOfOrNull { row -> row.cells.sumOf { it.colSpan } } ?: 1
    ).coerceAtLeast(1)

    val raw = FloatArray(maxCols) { idx ->
        gridWeights.getOrNull(idx)?.takeIf { it > 0f } ?: 1f
    }
    if (gridWeights.isEmpty()) {
        val firstFullRow = rows.firstOrNull { row ->
            row.cells.sumOf { it.colSpan } == maxCols && row.cells.all { it.colSpan == 1 && (it.widthWeight ?: 0f) > 0f }
        }
        if (firstFullRow != null) {
            firstFullRow.cells.forEachIndexed { idx, cell ->
                raw[idx] = cell.widthWeight ?: 1f
            }
        }
    }
    val sum = raw.sum().coerceAtLeast(1f)
    return raw.map { (it / sum).coerceAtLeast(0.06f) }
}

internal fun resolveWordRelPath(target: String): String {
    val clean = target.replace('\\', '/').removePrefix("/")
    return when {
        clean.startsWith("word/") -> clean
        clean.startsWith("../") -> clean.removePrefix("../")
        else -> "word/$clean"
    }
}

internal fun mapDocxSymbolChar(code: Int): Char {
    return when (code) {
        0xF0B7 -> '•'
        0xF0A7 -> '▪'
        0xF0D8 -> '➢'
        0xF0FC -> '✓'
        0xF0E0 -> '→'
        0xF0DF -> '←'
        else -> if (code in 32..0xFFFD) code.toChar() else '•'
    }
}

internal fun parseDocxHexColor(hex: String?): Long? {
    if (hex.isNullOrBlank()) return null
    val clean = hex.trim().removePrefix("#")
    if (clean.length == 6) {
        val rgb = clean.toLongOrNull(16) ?: return null
        return 0xFF000000L or rgb
    }
    if (clean.length == 8) {
        return clean.toLongOrNull(16)
    }
    return null
}

internal fun parseDocxHighlightColor(name: String?): Long? {
    return when (name) {
        "yellow" -> 0xFFFEF08A
        "green" -> 0xFFBBF7D0
        "cyan" -> 0xFFA5F3FC
        "magenta" -> 0xFFF5D0FE
        "blue" -> 0xFFBFDBFE
        "red" -> 0xFFFECACA
        "darkblue" -> 0xFF1E3A8A
        "darkcyan" -> 0xFF155E75
        "darkgreen" -> 0xFF14532D
        "darkmagenta" -> 0xFF701A75
        "darkred" -> 0xFF7F1D1D
        "darkyellow" -> 0xFFCA8A04
        "darkgray", "darkgrey" -> 0xFF6B7280
        "lightgray", "lightgrey" -> 0xFFE5E7EB
        "black" -> 0xFF111827
        else -> null
    }
}
