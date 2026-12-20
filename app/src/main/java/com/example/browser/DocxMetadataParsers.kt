package com.example.browser

import org.xmlpull.v1.XmlPullParser
import java.util.Locale

internal class DocxNumberingTracker(
    private val abstractLevels: Map<String, Map<Int, NumberLevelDef>>,
    private val numToAbstract: Map<String, String>,
    private val startOverrides: Map<Pair<String, Int>, Int>
) {
    private val counters = mutableMapOf<Pair<String, Int>, Int>()

    fun nextMarker(numId: String, level: Int): Pair<String, Float?> {
        val absId = numToAbstract[numId]
        val lvlDef = absId?.let { abstractLevels[it]?.get(level) }
        val numFmt = lvlDef?.numFmt ?: "bullet"
        val indentDp = lvlDef?.leftIndentDp

        if (numFmt == "none") return "" to indentDp
        if (numFmt == "bullet") {
            val cleanBullet = mapBulletSymbol(lvlDef?.lvlText, level)
            return cleanBullet to indentDp
        }

        val keysToReset = counters.keys.filter { it.first == numId && it.second > level }
        keysToReset.forEach { counters.remove(it) }

        val key = numId to level
        val startAt = startOverrides[key] ?: lvlDef?.start ?: 1
        val current = (counters[key]?.plus(1)) ?: startAt
        counters[key] = current

        val formattedCurrent = formatNumberValue(current, numFmt)
        val marker = lvlDef?.lvlText?.takeIf { it.isNotBlank() }?.let { template ->
            var out = template
            for (lvl in 0..level) {
                val placeholder = "%${lvl + 1}"
                if (out.contains(placeholder)) {
                    val valNum = if (lvl == level) current else (counters[numId to lvl] ?: 1)
                    val fmt = abstractLevels[absId]?.get(lvl)?.numFmt ?: numFmt
                    out = out.replace(placeholder, formatNumberValue(valNum, fmt))
                }
            }
            out
        } ?: "$formattedCurrent."
        return marker to indentDp
    }

    private fun mapBulletSymbol(raw: String?, level: Int): String {
        val fallback = when (level % 3) {
            0 -> "•"
            1 -> "◦"
            else -> "▪"
        }
        if (raw.isNullOrBlank()) return fallback
        val ch = raw.trim().firstOrNull() ?: return fallback
        return when (ch.code) {
            0xF0B7, 0xF0A7, 0x2022 -> "•"
            0x006F, 0x25CB, 0x25E6 -> "◦"
            0xF0A8, 0x25AA, 0x25A0 -> "▪"
            0xF0D8, 0x27A2 -> "➢"
            0xF0FC, 0x2713, 0x2714 -> "✓"
            else -> if (ch.code in 0xE000..0xF8FF) fallback else raw.trim()
        }
    }

    private fun formatNumberValue(n: Int, fmt: String): String {
        return when (fmt) {
            "lowerLetter" -> toAlpha(n, uppercase = false)
            "upperLetter" -> toAlpha(n, uppercase = true)
            "lowerRoman" -> toRoman(n).lowercase(Locale.US)
            "upperRoman" -> toRoman(n)
            "decimalZero" -> if (n < 10) "0$n" else n.toString()
            else -> n.toString()
        }
    }

    private fun toAlpha(num: Int, uppercase: Boolean): String {
        if (num <= 0) return num.toString()
        var n = num
        val sb = StringBuilder()
        while (n > 0) {
            n--
            val base = if (uppercase) 'A' else 'a'
            sb.append((base.code + (n % 26)).toChar())
            n /= 26
        }
        return sb.reverse().toString()
    }

    private fun toRoman(num: Int): String {
        if (num <= 0 || num >= 4000) return num.toString()
        val values = intArrayOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
        val romans = arrayOf("M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I")
        var rem = num
        val sb = StringBuilder()
        for (i in values.indices) {
            while (rem >= values[i]) {
                rem -= values[i]
                sb.append(romans[i])
            }
        }
        return sb.toString()
    }
}

internal fun parseDocxThemeColors(bytes: ByteArray): Map<String, Long> {
    val colors = mutableMapOf<String, Long>()
    val parser = newDocxXmlParser(bytes)
    var currentSlot: String? = null
    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
        when (event) {
            XmlPullParser.START_TAG -> {
                val tag = parser.docxLocalTag()
                when (tag) {
                    "dk1", "lt1", "dk2", "lt2",
                    "accent1", "accent2", "accent3", "accent4", "accent5", "accent6",
                    "hlink", "folHlink" -> currentSlot = tag
                    "srgbClr" -> {
                        val slot = currentSlot
                        val hex = parser.docxAttr("val")
                        if (slot != null && hex != null) {
                            parseDocxHexColor(hex)?.let { colors[slot] = it }
                        }
                    }
                    "sysClr" -> {
                        val slot = currentSlot
                        val hex = parser.docxAttr("lastClr") ?: parser.docxAttr("val")
                        if (slot != null && hex != null) {
                            parseDocxHexColor(hex)?.let { colors[slot] = it }
                        }
                    }
                }
            }
            XmlPullParser.END_TAG -> {
                if (parser.docxLocalTag() == currentSlot) currentSlot = null
            }
        }
        event = parser.next()
    }
    colors["dark1"] = colors["dk1"] ?: 0xFF111827
    colors["light1"] = colors["lt1"] ?: 0xFFFFFFFF
    colors["dark2"] = colors["dk2"] ?: 0xFF1F2937
    colors["light2"] = colors["lt2"] ?: 0xFFF3F4F6
    colors["text1"] = colors["dk1"] ?: 0xFF111827
    colors["background1"] = colors["lt1"] ?: 0xFFFFFFFF
    colors["hyperlink"] = colors["hlink"] ?: 0xFF1A56DB
    return colors
}

internal fun parseDocxRelsXml(bytes: ByteArray): Map<String, RelTarget> {
    val map = mutableMapOf<String, RelTarget>()
    val parser = newDocxXmlParser(bytes)
    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
        if (event == XmlPullParser.START_TAG && parser.docxLocalTag() == "Relationship") {
            val id = parser.docxAttr("Id").orEmpty()
            val target = parser.docxAttr("Target").orEmpty()
            val type = parser.docxAttr("Type").orEmpty()
            val mode = parser.docxAttr("TargetMode").orEmpty()
            if (id.isNotBlank() && target.isNotBlank()) {
                map[id] = RelTarget(
                    target = target,
                    type = type,
                    external = mode.equals("External", ignoreCase = true)
                )
            }
        }
        event = parser.next()
    }
    return map
}

internal fun parseDocxStylesXml(bytes: ByteArray, themeColors: Map<String, Long>): StylesBundle {
    val defaultPara = ParaStyleProps()
    val defaultRun = RunStyleProps(fontSizeSp = 11f)
    val rawStyles = linkedMapOf<String, WordStyleDef>()

    val parser = newDocxXmlParser(bytes)
    var inDocDefaults = false
    var inRPrDefault = false
    var inPPrDefault = false
    var currentStyleId: String? = null
    var currentStyleType = ""
    var currentStyleName = ""
    var currentBasedOn: String? = null
    var curPara = ParaStyleProps()
    var curRun = RunStyleProps()
    var inPPr = false
    var inRPr = false
    var inPBdr = false

    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
        when (event) {
            XmlPullParser.START_TAG -> {
                val tag = parser.docxLocalTag()
                when (tag) {
                    "docDefaults" -> inDocDefaults = true
                    "rPrDefault" -> if (inDocDefaults) inRPrDefault = true
                    "pPrDefault" -> if (inDocDefaults) inPPrDefault = true
                    "style" -> {
                        currentStyleId = parser.docxAttr("styleId")
                        currentStyleType = parser.docxAttr("type").orEmpty()
                        currentStyleName = ""
                        currentBasedOn = null
                        curPara = ParaStyleProps()
                        curRun = RunStyleProps()
                    }
                    "name" -> if (currentStyleId != null) {
                        currentStyleName = parser.docxAttr("val").orEmpty()
                    }
                    "basedOn" -> if (currentStyleId != null) {
                        currentBasedOn = parser.docxAttr("val")
                    }
                    "pPr" -> {
                        inPPr = true
                        inPBdr = false
                    }
                    "rPr" -> inRPr = true
                    "pBdr" -> if (inPPr) inPBdr = true
                    else -> {
                        val targetPara = when {
                            inPPrDefault && inPPr -> defaultPara
                            currentStyleId != null && inPPr -> curPara
                            else -> null
                        }
                        val targetRun = when {
                            inRPrDefault && inRPr -> defaultRun
                            currentStyleId != null && inRPr -> curRun
                            else -> null
                        }
                        if (targetPara != null) {
                            applyDocxParaPropertyTag(parser, tag, targetPara, inPBdr, themeColors)
                        }
                        if (targetRun != null) {
                            applyDocxRunPropertyTag(parser, tag, targetRun, themeColors)
                        }
                    }
                }
            }
            XmlPullParser.END_TAG -> {
                when (parser.docxLocalTag()) {
                    "docDefaults" -> inDocDefaults = false
                    "rPrDefault" -> inRPrDefault = false
                    "pPrDefault" -> inPPrDefault = false
                    "pBdr" -> inPBdr = false
                    "pPr" -> {
                        inPPr = false
                        inPBdr = false
                    }
                    "rPr" -> inRPr = false
                    "style" -> {
                        val id = currentStyleId
                        if (!id.isNullOrBlank()) {
                            rawStyles[id] = WordStyleDef(
                                id = id,
                                type = currentStyleType,
                                name = currentStyleName,
                                basedOn = currentBasedOn,
                                paraProps = curPara,
                                runProps = curRun
                            )
                        }
                        currentStyleId = null
                    }
                }
            }
        }
        event = parser.next()
    }

    val resolved = linkedMapOf<String, WordStyleDef>()
    fun resolveStyle(id: String, visiting: MutableSet<String>): WordStyleDef? {
        resolved[id]?.let { return it }
        val raw = rawStyles[id] ?: return null
        if (!visiting.add(id)) return raw
        val mergedPara = defaultPara.copy()
        val mergedRun = defaultRun.copy()
        raw.basedOn?.let { baseId ->
            resolveStyle(baseId, visiting)?.let { base ->
                mergedPara.overlayFrom(base.paraProps)
                mergedRun.overlayFrom(base.runProps)
            }
        }
        mergedPara.overlayFrom(raw.paraProps)
        mergedRun.overlayFrom(raw.runProps)
        visiting.remove(id)
        val result = raw.copy(paraProps = mergedPara, runProps = mergedRun)
        resolved[id] = result
        return result
    }
    rawStyles.keys.forEach { resolveStyle(it, mutableSetOf()) }

    return StylesBundle(defaultPara, defaultRun, resolved)
}

internal fun parseDocxNumberingXml(bytes: ByteArray): DocxNumberingTracker {
    val abstractLevels = mutableMapOf<String, MutableMap<Int, NumberLevelDef>>()
    val numToAbstract = mutableMapOf<String, String>()
    val startOverrides = mutableMapOf<Pair<String, Int>, Int>()

    val parser = newDocxXmlParser(bytes)
    var curAbsId: String? = null
    var curLvl: Int? = null
    var curFmt = "bullet"
    var curText = ""
    var curStart = 1
    var curIndent: Float? = null
    var curNumId: String? = null
    var curOverrideLvl: Int? = null

    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
        when (event) {
            XmlPullParser.START_TAG -> {
                when (parser.docxLocalTag()) {
                    "abstractNum" -> curAbsId = parser.docxAttr("abstractNumId")
                    "lvl" -> {
                        if (curAbsId != null) {
                            curLvl = parser.docxAttr("ilvl")?.toIntOrNull() ?: 0
                            curFmt = "bullet"
                            curText = ""
                            curStart = 1
                            curIndent = null
                        }
                    }
                    "start" -> parser.docxAttr("val")?.toIntOrNull()?.let { curStart = it }
                    "numFmt" -> parser.docxAttr("val")?.let { curFmt = it }
                    "lvlText" -> parser.docxAttr("val")?.let { curText = it }
                    "ind" -> {
                        val leftTwips = (parser.docxAttr("left") ?: parser.docxAttr("start"))?.toFloatOrNull()
                        if (leftTwips != null) {
                            curIndent = (leftTwips / 20f).coerceIn(0f, 180f)
                        }
                    }
                    "num" -> curNumId = parser.docxAttr("numId")
                    "abstractNumId" -> {
                        val nid = curNumId
                        val absVal = parser.docxAttr("val")
                        if (nid != null && absVal != null) {
                            numToAbstract[nid] = absVal
                        }
                    }
                    "lvlOverride" -> if (curNumId != null) {
                        curOverrideLvl = parser.docxAttr("ilvl")?.toIntOrNull()
                    }
                    "startOverride" -> {
                        val nid = curNumId
                        val lvl = curOverrideLvl
                        val startVal = parser.docxAttr("val")?.toIntOrNull()
                        if (nid != null && lvl != null && startVal != null) {
                            startOverrides[nid to lvl] = startVal
                        }
                    }
                }
            }
            XmlPullParser.END_TAG -> {
                when (parser.docxLocalTag()) {
                    "lvl" -> {
                        val absId = curAbsId
                        val lvl = curLvl
                        if (absId != null && lvl != null) {
                            val map = abstractLevels.getOrPut(absId) { mutableMapOf() }
                            map[lvl] = NumberLevelDef(lvl, curFmt, curText, curStart, curIndent)
                        }
                        curLvl = null
                    }
                    "abstractNum" -> curAbsId = null
                    "lvlOverride" -> curOverrideLvl = null
                    "num" -> curNumId = null
                }
            }
        }
        event = parser.next()
    }
    return DocxNumberingTracker(abstractLevels, numToAbstract, startOverrides)
}

internal fun applyDocxParaPropertyTag(
    parser: XmlPullParser,
    tag: String,
    target: ParaStyleProps,
    inPBdr: Boolean,
    themeColors: Map<String, Long>
) {
    when (tag) {
        "jc" -> {
            target.align = when (parser.docxAttr("val")?.lowercase(Locale.US)) {
                "center" -> WordTextAlign.CENTER
                "right", "end" -> WordTextAlign.END
                "both", "distribute" -> WordTextAlign.JUSTIFY
                else -> WordTextAlign.START
            }
        }
        "ind" -> {
            val left = (parser.docxAttr("left") ?: parser.docxAttr("start"))?.toFloatOrNull()
            val hanging = parser.docxAttr("hanging")?.toFloatOrNull()
            val firstLine = parser.docxAttr("firstLine")?.toFloatOrNull()
            if (left != null) target.leftIndentDp = left / 20f
            if (firstLine != null) target.firstLineIndentDp = firstLine / 20f
            else if (hanging != null) target.firstLineIndentDp = -(hanging / 20f)
        }
        "spacing" -> {
            val before = parser.docxAttr("before")?.toFloatOrNull()
            val after = parser.docxAttr("after")?.toFloatOrNull()
            val line = parser.docxAttr("line")?.toFloatOrNull()
            val lineRule = parser.docxAttr("lineRule").orEmpty()
            if (before != null) target.spaceBeforeDp = before / 20f
            if (after != null) target.spaceAfterDp = after / 20f
            if (line != null && (lineRule.isEmpty() || lineRule == "auto")) {
                target.lineSpacingMult = (line / 240f) * 1.24f
            }
        }
        "shd" -> {
            val fill = parser.docxAttr("fill")
            val themeFill = parser.docxAttr("themeFill")
            target.shadingArgb = when {
                !fill.isNullOrBlank() && !fill.equals("auto", ignoreCase = true) -> parseDocxHexColor(fill)
                !themeFill.isNullOrBlank() -> themeColors[themeFill]
                else -> target.shadingArgb
            }
        }
        "left", "start" -> if (inPBdr) {
            val bVal = parser.docxAttr("val")
            if (!bVal.equals("none", ignoreCase = true) && !bVal.equals("nil", ignoreCase = true)) {
                target.hasLeftBorder = true
                parser.docxAttr("color")?.let { target.leftBorderColorArgb = parseDocxHexColor(it) }
            }
        }
        "bottom" -> if (inPBdr) {
            val bVal = parser.docxAttr("val")
            if (!bVal.equals("none", ignoreCase = true) && !bVal.equals("nil", ignoreCase = true)) {
                target.hasBottomBorder = true
            }
        }
        "numId" -> parser.docxAttr("val")?.let { target.numId = it }
        "ilvl" -> parser.docxAttr("val")?.toIntOrNull()?.let { target.ilvl = it }
        "outlineLvl" -> parser.docxAttr("val")?.toIntOrNull()?.let { target.outlineLvl = it }
        "pageBreakBefore" -> {
            val v = parser.docxAttr("val")
            target.pageBreakBefore = v != "0" && v != "false"
        }
    }
}

internal fun applyDocxRunPropertyTag(
    parser: XmlPullParser,
    tag: String,
    target: RunStyleProps,
    themeColors: Map<String, Long>
) {
    when (tag) {
        "b" -> {
            val v = parser.docxAttr("val")
            target.bold = v != "0" && !v.equals("false", ignoreCase = true)
        }
        "i" -> {
            val v = parser.docxAttr("val")
            target.italic = v != "0" && !v.equals("false", ignoreCase = true)
        }
        "u" -> {
            val v = parser.docxAttr("val")
            target.underline = v == null || (!v.equals("none", ignoreCase = true) && v != "0" && !v.equals("false", ignoreCase = true))
        }
        "strike", "dstrike" -> {
            val v = parser.docxAttr("val")
            target.strike = v != "0" && !v.equals("false", ignoreCase = true)
        }
        "caps" -> {
            val v = parser.docxAttr("val")
            target.caps = v != "0" && !v.equals("false", ignoreCase = true)
        }
        "sz" -> {
            val halfPts = parser.docxAttr("val")?.toFloatOrNull()
            if (halfPts != null && halfPts > 0f) {
                target.fontSizeSp = (halfPts / 2f).coerceIn(7f, 48f)
            }
        }
        "color" -> {
            val hex = parser.docxAttr("val")
            val theme = parser.docxAttr("themeColor")
            when {
                !hex.isNullOrBlank() && !hex.equals("auto", ignoreCase = true) -> {
                    parseDocxHexColor(hex)?.let { target.colorArgb = it }
                }
                !theme.isNullOrBlank() -> {
                    themeColors[theme]?.let { target.colorArgb = it }
                }
            }
        }
        "highlight" -> {
            val name = parser.docxAttr("val")?.lowercase(Locale.US)
            parseDocxHighlightColor(name)?.let { target.highlightArgb = it }
        }
        "shd" -> {
            val fill = parser.docxAttr("fill")
            if (!fill.isNullOrBlank() && !fill.equals("auto", ignoreCase = true)) {
                parseDocxHexColor(fill)?.let { target.highlightArgb = it }
            }
        }
        "vertAlign" -> {
            target.verticalAlign = when (parser.docxAttr("val")?.lowercase(Locale.US)) {
                "superscript" -> WordVerticalAlign.SUPERSCRIPT
                "subscript" -> WordVerticalAlign.SUBSCRIPT
                else -> WordVerticalAlign.BASELINE
            }
        }
        "rFonts" -> {
            val fontRaw = (parser.docxAttr("ascii")
                ?: parser.docxAttr("hAnsi")
                ?: parser.docxAttr("cs")
                ?: parser.docxAttr("eastAsia")).orEmpty()
            val font = fontRaw.lowercase(Locale.US)
            if (font.isNotBlank()) {
                val bijoy = BijoyUnicodeConverter.isBijoyFontName(fontRaw)
                target.isBijoyFont = bijoy
                target.isMonospace = !bijoy && (font.contains("mono") || font.contains("courier") || font.contains("consolas"))
                target.isSerif = !bijoy && !(target.isMonospace ?: false) && (font.contains("times") || font.contains("georgia") || font.contains("garamond") || font.contains("cambria") || font.contains("serif"))
            }
        }
    }
}
