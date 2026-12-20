package com.example.browser

import android.content.Context
import android.net.Uri
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.Reader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

private const val MAX_DOC_ZIP_ENTRY_BYTES = 12 * 1024 * 1024
private const val MAX_DOC_ZIP_TOTAL_BYTES = 32 * 1024 * 1024

internal fun openDocumentInputStream(context: Context, uri: Uri): InputStream {
    if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
        return File(uri.path!!).inputStream()
    }
    return context.contentResolver.openInputStream(uri)
        ?: error("Unable to open document stream")
}

internal fun copyUriToDocumentCacheFile(
    context: Context,
    uri: Uri,
    cacheDir: File,
    displayName: String
): File {
    if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
        val f = File(uri.path!!)
        if (f.exists() && f.canRead()) return f
    }
    val safe = BrowserDownloadHelper.sanitizeFileName(displayName, "document.pdf")
    val target = File(cacheDir, "${System.currentTimeMillis()}_$safe")
    openDocumentInputStream(context, uri).use { input ->
        target.outputStream().use { output -> input.copyTo(output) }
    }
    return target
}

internal fun isDocumentZipHeader(bytes: ByteArray): Boolean {
    return bytes.size >= 4 &&
        bytes[0] == 0x50.toByte() &&
        bytes[1] == 0x4B.toByte() &&
        (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte())
}

internal fun isDocumentRtfHeader(bytes: ByteArray): Boolean {
    if (bytes.size < 5) return false
    val prefix = String(bytes, 0, minOf(bytes.size, 16), Charsets.US_ASCII).trimStart()
    return prefix.startsWith("{\\rtf")
}

internal fun readDocumentZipEntries(input: InputStream, pathPrefixFilter: (String) -> Boolean): Map<String, ByteArray> {
    val entries = linkedMapOf<String, ByteArray>()
    var totalBytes = 0L
    ZipInputStream(input).use { zis ->
        while (true) {
            val entry = zis.nextEntry ?: break
            val name = entry.name.replace('\\', '/')
            if (!entry.isDirectory && pathPrefixFilter(name)) {
                val data = zis.readBoundedDocumentBytes(MAX_DOC_ZIP_ENTRY_BYTES)
                totalBytes += data.size
                if (totalBytes <= MAX_DOC_ZIP_TOTAL_BYTES) {
                    entries[name] = data
                }
            }
            zis.closeEntry()
        }
    }
    return entries
}

private fun InputStream.readBoundedDocumentBytes(maxBytes: Int): ByteArray {
    val buffer = ByteArray(8192)
    val out = java.io.ByteArrayOutputStream()
    var total = 0
    while (total < maxBytes) {
        val read = read(buffer, 0, minOf(buffer.size, maxBytes - total))
        if (read <= 0) break
        out.write(buffer, 0, read)
        total += read
    }
    return out.toByteArray()
}

internal fun newDocumentXmlParser(bytes: ByteArray): XmlPullParser {
    return try {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        factory.newPullParser().apply {
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }
    } catch (_: RuntimeException) {
        DocumentDomEventPullParser(bytes)
    }
}

private class DocumentDomEventPullParser(bytes: ByteArray) : XmlPullParser {
    private data class XmlEvent(
        val type: Int,
        val name: String? = null,
        val text: String? = null,
        val attrs: Map<String, String> = emptyMap()
    )

    private val events: List<XmlEvent> = buildList {
        add(XmlEvent(XmlPullParser.START_DOCUMENT))
        val doc = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
        }.newDocumentBuilder().parse(ByteArrayInputStream(bytes))

        fun visit(node: Node) {
            when (node.nodeType) {
                Node.ELEMENT_NODE -> {
                    val el = node as Element
                    val attrMap = LinkedHashMap<String, String>(el.attributes.length)
                    for (i in 0 until el.attributes.length) {
                        val a = el.attributes.item(i)
                        attrMap[a.nodeName] = a.nodeValue.orEmpty()
                    }
                    add(XmlEvent(XmlPullParser.START_TAG, name = el.tagName, attrs = attrMap))
                    val children = el.childNodes
                    for (i in 0 until children.length) {
                        visit(children.item(i))
                    }
                    add(XmlEvent(XmlPullParser.END_TAG, name = el.tagName))
                }
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    val value = node.nodeValue.orEmpty()
                    if (value.isNotEmpty()) {
                        add(XmlEvent(XmlPullParser.TEXT, text = value))
                    }
                }
            }
        }
        doc.documentElement?.let(::visit)
        add(XmlEvent(XmlPullParser.END_DOCUMENT))
    }

    private var cursor = 0

    override fun getEventType(): Int = events[cursor].type
    override fun next(): Int {
        if (cursor < events.lastIndex) cursor++
        return events[cursor].type
    }
    override fun getName(): String? = events[cursor].name
    override fun getText(): String? = events[cursor].text
    override fun getAttributeValue(namespace: String?, name: String?): String? =
        if (name == null) null else events[cursor].attrs[name]
    override fun getAttributeCount(): Int = events[cursor].attrs.size
    override fun getAttributeName(index: Int): String = events[cursor].attrs.keys.elementAt(index)
    override fun getAttributeValue(index: Int): String = events[cursor].attrs.values.elementAt(index)

    override fun setFeature(name: String?, state: Boolean) = Unit
    override fun getFeature(name: String?): Boolean = false
    override fun setProperty(name: String?, value: Any?) = Unit
    override fun getProperty(name: String?): Any? = null
    override fun setInput(reader: Reader?) = Unit
    override fun setInput(inputStream: InputStream?, inputEncoding: String?) = Unit
    override fun getInputEncoding(): String = "UTF-8"
    override fun defineEntityReplacementText(entityName: String?, replacementText: String?) = Unit
    override fun getNamespaceCount(depth: Int): Int = 0
    override fun getNamespacePrefix(pos: Int): String? = null
    override fun getNamespaceUri(pos: Int): String? = null
    override fun getNamespace(prefix: String?): String? = null
    override fun getDepth(): Int = 0
    override fun getPositionDescription(): String = ""
    override fun getLineNumber(): Int = 0
    override fun getColumnNumber(): Int = 0
    override fun isWhitespace(): Boolean = events[cursor].text?.isBlank() == true
    override fun getTextCharacters(holderForStartAndLength: IntArray?): CharArray =
        (events[cursor].text ?: "").toCharArray()
    override fun getNamespace(): String = ""
    override fun getPrefix(): String? = null
    override fun isEmptyElementTag(): Boolean = false
    override fun getAttributeNamespace(index: Int): String = ""
    override fun getAttributePrefix(index: Int): String? = null
    override fun getAttributeType(index: Int): String = "CDATA"
    override fun isAttributeDefault(index: Int): Boolean = false
    override fun nextToken(): Int = next()
    override fun require(type: Int, namespace: String?, name: String?) = Unit
    override fun nextText(): String = if (next() == XmlPullParser.TEXT) (getText() ?: "") else ""
    override fun nextTag(): Int = next()
}

internal fun extractReadableTextFromBinary(bytes: ByteArray): List<String> {
    val segments = mutableListOf<String>()
    val rawLatin = String(bytes, Charsets.ISO_8859_1).lowercase(Locale.US)
    val binaryMentionsBijoy = rawLatin.contains("sutonny") || rawLatin.contains("bijoy")

    val utf16Buf = StringBuilder()
    if (bytes.size >= 4) {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        while (bb.remaining() >= 2) {
            val ch = bb.short.toInt() and 0xFFFF
            val c = ch.toChar()
            if (ch in 32..126 ||
                ch in 0x0980..0x09FF ||
                ch in 0x00A0..0x024F ||
                ch == 10 ||
                ch == 13 ||
                ch == 9 ||
                BijoyUnicodeConverter.isCp1252ExtendedChar(c)
            ) {
                utf16Buf.append(c)
            } else {
                flushBinaryTextRun(utf16Buf, segments)
            }
        }
        flushBinaryTextRun(utf16Buf, segments)
    }

    if (segments.size < 4) {
        val cp1252Buf = StringBuilder()
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if (c in 32..126 || c == 10 || c == 13 || c == 9 || c >= 0x80) {
                cp1252Buf.append(BijoyUnicodeConverter.decodeCp1252Byte(c))
            } else {
                flushBinaryTextRun(cp1252Buf, segments)
            }
        }
        flushBinaryTextRun(cp1252Buf, segments)
    }

    return segments
        .filterNot { line ->
            line.startsWith("Root Entry", ignoreCase = true) ||
                line.startsWith("Microsoft ", ignoreCase = true) ||
                line.contains("SummaryInformation") ||
                line.all { !it.isLetterOrDigit() }
        }
        .map { line ->
            if (BijoyUnicodeConverter.looksLikeBijoyAnsi(line) ||
                (binaryMentionsBijoy && !BijoyUnicodeConverter.containsUnicodeBengali(line) &&
                    line.any { it.code > 127 })
            ) {
                BijoyUnicodeConverter.convertToUnicode(line)
            } else {
                line
            }
        }
        .take(500)
}

private fun flushBinaryTextRun(buf: StringBuilder, out: MutableList<String>) {
    if (buf.isEmpty()) return
    buf.toString()
        .split('\r', '\n')
        .map { it.trim() }
        .filter { it.length >= 3 && it.any { c -> c.isLetterOrDigit() } }
        .forEach { out.add(it) }
    buf.clear()
}
