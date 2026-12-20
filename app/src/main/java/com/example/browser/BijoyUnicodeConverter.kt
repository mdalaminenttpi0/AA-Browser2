package com.example.browser

import java.util.Locale

/**
 * Bidirectional / full SutonnyMJ & Bijoy Classic ANSI <-> Unicode Bengali support:
 * - Recognizes Bijoy font families (SutonnyMJ, SutonnyOMJ, Bijoy, TonnyBanglaMJ, *MJ, etc.)
 *   while leaving Unicode Bangla fonts (Noto Sans Bengali, Nikosh, Kalpurush, SolaimanLipi, etc.) untouched.
 * - Converts Bijoy ANSI text into normalized Unicode Bangla with full conjuncts, pre-base kar reordering
 *   (ি, ে, ৈ), composite kars (ো, ৌ), reph (© -> র্), phalas (্র, ্য, ্ব, ্ম, ্ল), and Windows-1252 byte decoding.
 * - Provides a conservative heuristic [looksLikeBijoyAnsi] for unlabeled CSV/legacy files, plus a lightweight
 *   DOM script [BIJOY_WEB_DOM_CONVERTER_JS] for legacy Bijoy-styled HTML pages and previews.
 */
object BijoyUnicodeConverter {

    private const val PRE_I = '\uE001'   // w -> ি (\u09BF)
    private const val PRE_E = '\uE002'   // †, ‡ -> ে (\u09C7)
    private const val PRE_OI = '\uE003'  // ‰, ˆ -> ৈ (\u09C8)
    private const val REPH_MARK = '\uE004' // © -> র্ before preceding consonant cluster

    private const val HASANTA = '\u09CD'
    private const val NUKTA = '\u09BC'

    private val KNOWN_UNICODE_BENGALI_FONTS = setOf(
        "nikosh", "nikoshban", "nikoshlight", "kalpurush", "solaimanlipi", "siyamrupali",
        "siyam rupali", "vrinda", "shonar bangla", "shonarbangla", "noto sans bengali",
        "noto serif bengali", "hind siliguri", "tiro bangla", "baloo da", "galada",
        "mina", "atma", "mukti", "ekushey", "lohit bengali", "adorsholipi", "ruposhi bangla",
        "ben sen", "bensen", "mitra mono", "akaash", "likhan", "rupali", "sonar bangla"
    )

    private val BIJOY_FONT_KEYWORDS = listOf(
        "sutonny", "bijoy", "tonny", "dhanshiri", "kiron", "chandraboti", "nandini",
        "sulekha", "chaya", "rupsha", "prothoma", "moinamoti", "modhumoti", "kopotakkho",
        "amarbangla", "bangsee", "boishakhi", "borno", "karnaphuli", "padma", "meghna",
        "jamuna", "surma", "titash", "ichamoti"
    )

    /**
     * Returns true when [fontName] identifies a legacy Bijoy ANSI font (such as SutonnyMJ / SutonnyOMJ).
     */
    fun isBijoyFontName(fontName: String?): Boolean {
        val clean = fontName?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() } ?: return false
        if (KNOWN_UNICODE_BENGALI_FONTS.any { clean.contains(it) }) return false
        if (clean.contains("unicode")) return false
        if (BIJOY_FONT_KEYWORDS.any { clean.contains(it) }) return true
        // Most classic Bijoy fonts end in "MJ" or "OMJ" (e.g. SutonnyMJ, TonnyBanglaMJ, AnandaMJ)
        val tokens = clean.split(',', ';', '-', '_', ' ')
        return tokens.any { tok ->
            tok.length >= 4 && (tok.endsWith("mj") || tok.endsWith("omj"))
        }
    }

    /**
     * Decodes a raw 8-bit Windows-1252 byte (0x00..0xFF) to its proper Unicode char.
     * Crucially maps 0x80..0x9F (including †, ‡, ‰, Š, ‹, Œ, ‘, ’, “, ”, –, —, š, ›, œ, Ÿ)
     * instead of leaving them as C1 control codes.
     */
    fun decodeCp1252Byte(byteVal: Int): Char {
        val b = byteVal and 0xFF
        return when (b) {
            0x80 -> '\u20AC'
            0x82 -> '\u201A'
            0x83 -> '\u0192'
            0x84 -> '\u201E'
            0x85 -> '\u2026'
            0x86 -> '\u2020' // †
            0x87 -> '\u2021' // ‡
            0x88 -> '\u02C6' // ˆ
            0x89 -> '\u2030' // ‰
            0x8A -> '\u0160' // Š
            0x8B -> '\u2039' // ‹
            0x8C -> '\u0152' // Œ
            0x8E -> '\u017D' // Ž
            0x91 -> '\u2018' // ‘
            0x92 -> '\u2019' // ’
            0x93 -> '\u201C' // “
            0x94 -> '\u201D' // ”
            0x95 -> '\u2022' // •
            0x96 -> '\u2013' // –
            0x97 -> '\u2014' // —
            0x98 -> '\u02DC' // ˜
            0x99 -> '\u2122' // ™
            0x9A -> '\u0161' // š
            0x9B -> '\u203A' // ›
            0x9C -> '\u0153' // œ
            0x9E -> '\u017E' // ž
            0x9F -> '\u0178' // Ÿ
            else -> b.toChar()
        }
    }

    /**
     * Repairs C1 control characters (`\u0080..\u009F`) accidentally produced when CP1252 bytes
     * were decoded as ISO-8859-1.
     */
    fun repairCp1252ControlChars(text: String): String {
        var needsRepair = false
        for (ch in text) {
            if (ch.code in 0x80..0x9F) {
                needsRepair = true
                break
            }
        }
        if (!needsRepair) return text
        return buildString(text.length) {
            for (ch in text) {
                if (ch.code in 0x80..0x9F) {
                    append(decodeCp1252Byte(ch.code))
                } else {
                    append(ch)
                }
            }
        }
    }

    fun isCp1252ExtendedChar(ch: Char): Boolean {
        return ch in "\u2020\u2021\u2030\u0160\u2039\u0152\u017D\u2018\u2019\u201C\u201D\u2022\u2013\u2014\u02DC\u2122\u0161\u203A\u0153\u017E\u0178\u201A\u0192\u201E\u2026\u02C6\u20AC"
    }

    fun containsUnicodeBengali(text: String): Boolean {
        for (ch in text) {
            if (ch.code in 0x0980..0x09FF) return true
        }
        return false
    }

    /**
     * Conservative heuristic for unlabeled text (CSV/legacy binary).
     * Returns true when text contains strong SutonnyMJ/Bijoy markers and zero Unicode Bengali.
     */
    fun looksLikeBijoyAnsi(rawText: String): Boolean {
        if (rawText.isBlank()) return false
        val text = repairCp1252ControlChars(rawText)
        if (containsUnicodeBengali(text)) return false

        // High-confidence Bijoy ANSI character markers rarely/never appearing alongside ASCII letters in English
        var markerScore = 0
        for (i in text.indices) {
            val ch = text[i]
            when (ch) {
                '\u00FF', // ÿ (ক্ষ)
                '\u00AF', // ¯ (স্)
                '\u00A4', // ¤ (ম্)
                '\u00A5', // ¥ (্ম)
                '\u00A6', // ¦ (্ব)
                '\u00A8', // ¨ (্য)
                '\u00AA', // ª (্র)
                '\u00C1', // Á (জ্ঞ)
                '\u00C4', // Ä
                '\u00C5', // Å
                '\u00C6', // Æ
                '\u00CB', // Ë
                '\u00CD', // Í
                '\u00CE', // Î
                '\u00D6', // Ö (্র)
                '\u00D7', // ×
                '\u00D8', // Ø
                '\u00DB', // Û
                '\u00DC', // Ü
                '\u00DF', // ß
                '\u00E3', // ã
                '\u00E6', // æ
                '\u00ED', // í
                '\u00EF', // ï
                '\u00F3', // ó
                '\u00F4', // ô
                '\u00FA', // ú
                '\u2020', // † (ে)
                '\u2021', // ‡ (ে)
                '\u2030', // ‰ (ৈ)
                '\u201E', // „ (ৃ)
                '\u0161', // š (ন্)
                '\u203A', // › (ন্)
                '\u2039', // ‹ (ক)
                '\u0153'  // œ (্ন)
                -> {
                    val prevAlpha = i > 0 && (text[i - 1].isLetter() || text[i - 1] == ' ')
                    val nextAlpha = i + 1 < text.length && text[i + 1].isLetter()
                    if (prevAlpha || nextAlpha) {
                        markerScore += 2
                    }
                }
            }
        }
        if (markerScore >= 2) return true

        // Also recognize classic pure-ASCII Bijoy letter sequences like "Avgvi", "evsjv", "Avwg", "Kwi"
        val asciiPatterns = listOf("Avgvi", "evsjv", "Kwi", "cÖwZ", "Avwg", "Zzwg", "Avgiv", "†mvbvi", "evsjv‡")
        if (asciiPatterns.any { text.contains(it) }) return true

        return false
    }

    /**
     * Converts Bijoy ANSI (SutonnyMJ / Bijoy Classic) encoded text into normalized Unicode Bengali.
     */
    fun convertToUnicode(rawInput: String): String {
        if (rawInput.isEmpty()) return rawInput
        val input = repairCp1252ControlChars(rawInput)
        // If input is already Unicode Bengali with zero Bijoy markers, return as-is
        if (containsUnicodeBengali(input) && !looksLikeBijoyAnsi(input)) {
            return input
        }

        val mapped = StringBuilder(input.length + 16)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            val prevEndsWithHasanta = mapped.isNotEmpty() && mapped[mapped.length - 1] == HASANTA

            when (ch) {
                // Pre-base vowel signs (marked for cluster reordering)
                'w' -> mapped.append(PRE_I)
                '\u2020', '\u2021' -> mapped.append(PRE_E) // †, ‡
                '\u2030', '\u02C6' -> mapped.append(PRE_OI) // ‰, ˆ

                // Reph (moves before preceding consonant cluster)
                '\u00A9' -> mapped.append(REPH_MARK) // ©

                // Vowels & Consonants
                'A' -> {
                    if (i + 1 < input.length && input[i + 1] == 'v') {
                        mapped.append('\u0986') // আ
                        i++
                    } else {
                        mapped.append('\u0985') // অ
                    }
                }
                'B' -> mapped.append('\u0987') // ই
                'C' -> mapped.append('\u0988') // ঈ
                'D' -> mapped.append('\u0989') // উ
                'E' -> mapped.append('\u098A') // ঊ
                'F' -> mapped.append('\u098B') // ঋ
                'G' -> mapped.append('\u098F') // এ
                'H' -> mapped.append('\u0990') // ঐ
                'I' -> mapped.append('\u0993') // ও
                'J' -> mapped.append('\u0994') // ঔ

                'K' -> mapped.append('\u0995') // ক
                'L' -> mapped.append('\u0996') // খ
                'M' -> mapped.append('\u0997') // গ
                'N' -> mapped.append('\u0998') // ঘ
                'O' -> mapped.append('\u0999') // ঙ
                'P' -> mapped.append('\u099A') // চ
                'Q' -> mapped.append('\u099B') // ছ
                'R' -> mapped.append('\u099C') // জ
                'S' -> mapped.append('\u099D') // ঝ
                'T' -> mapped.append('\u099E') // ঞ
                'U' -> mapped.append('\u099F') // ট
                'V' -> mapped.append('\u09A0') // ঠ
                'W' -> mapped.append('\u09A1') // ড
                'X' -> mapped.append('\u09A2') // ঢ
                'Y' -> mapped.append('\u09A3') // ণ
                'Z' -> mapped.append('\u09A4') // ত
                '_' -> mapped.append('\u09A5') // থ
                '`' -> mapped.append('\u09A6') // দ
                'a' -> mapped.append('\u09A7') // ধ
                'b' -> mapped.append('\u09A8') // ন
                'c' -> mapped.append('\u09AA') // প
                'd' -> mapped.append('\u09AB') // ফ
                'e' -> mapped.append('\u09AC') // ব
                'f' -> mapped.append('\u09AD') // ভ
                'g' -> mapped.append('\u09AE') // ম
                'h' -> mapped.append('\u09AF') // য
                'i' -> mapped.append('\u09B0') // র
                'j' -> mapped.append('\u09B2') // ল
                'k' -> mapped.append('\u09B6') // শ
                'l' -> mapped.append('\u09B7') // ষ
                'm' -> mapped.append('\u09B8') // স
                'n' -> mapped.append('\u09B9') // হ
                'o' -> mapped.append('\u09DC') // ড়
                'p' -> mapped.append('\u09DD') // ঢ়
                'q' -> mapped.append('\u09DF') // য়
                'r' -> mapped.append('\u09CE') // ৎ
                's' -> mapped.append('\u0982') // ং
                't' -> mapped.append('\u0983') // ঃ
                'u' -> mapped.append('\u0981') // ঁ

                // Bengali Digits
                '0' -> mapped.append('\u09E6')
                '1' -> mapped.append('\u09E7')
                '2' -> mapped.append('\u09E8')
                '3' -> mapped.append('\u09E9')
                '4' -> mapped.append('\u09EA')
                '5' -> mapped.append('\u09EB')
                '6' -> mapped.append('\u09EC')
                '7' -> mapped.append('\u09ED')
                '8' -> mapped.append('\u09EE')
                '9' -> mapped.append('\u09EF')

                // Vowel Kars & Hasanta
                'v' -> mapped.append('\u09BE') // া
                'x' -> mapped.append('\u09C0') // ী
                'y', 'z', '\u201A', '\u0192', '\u00E6' -> mapped.append('\u09C1') // ু
                '~' -> mapped.append('\u09C2') // ূ
                '\u201E', '\u2026' -> mapped.append('\u09C3') // ৃ („, …)
                '\u0160', '\u0152' -> mapped.append('\u09D7') // ৗ (Š, Œ)
                '&' -> if (!prevEndsWithHasanta) mapped.append(HASANTA)
                '|' -> mapped.append('\u0964') // ।

                // Half-forms & subjoined glyphs (CP1252)
                '\u2039' -> mapped.append('\u0995') // ‹ -> ক (e.g., ¯‹zj -> স্কুল)
                '\u0161', '\u203A' -> { // š, › -> ন্
                    if (prevEndsWithHasanta) {
                        mapped.append('\u09A8').append(HASANTA)
                    } else {
                        mapped.append("\u09A8\u09CD")
                    }
                }
                '\u0153' -> { // œ -> ্ন (e.g., fMœ -> ভগ্ন)
                    if (!prevEndsWithHasanta) mapped.append(HASANTA)
                    mapped.append('\u09A8')
                }
                '\u2018' -> { // ‘ -> তু (e.g., wKš‘ -> কিন্তু, e¯‘ -> বস্তু)
                    if (!prevEndsWithHasanta) mapped.append(HASANTA)
                    mapped.append("\u09A4\u09C1")
                }
                '\u2019' -> { // ’ -> থ (e.g., ¯’vb -> স্থান)
                    if (!prevEndsWithHasanta) mapped.append(HASANTA)
                    mapped.append('\u09A5')
                }
                '\u201D' -> { // ” -> চ্ (e.g., B”Qv -> ইচ্ছা, ¯^”Q -> স্বচ্ছ)
                    mapped.append("\u099A\u09CD")
                }
                '\u2013', '\u2014' -> { // –, — -> ত after hasanta, or dash
                    if (prevEndsWithHasanta) {
                        mapped.append('\u09A4')
                    } else {
                        mapped.append(ch)
                    }
                }
                '\u0178' -> { // Ÿ -> ্ব (e.g., AvnŸvb -> আহ্বান, aŸwb -> ধ্বনি)
                    if (!prevEndsWithHasanta) mapped.append(HASANTA)
                    mapped.append('\u09AC')
                }
                '^' -> { // ^ -> ্ব / ব after half-form (e.g., ¯^ -> স্ব, m¤^ -> ম্ব)
                    if (!prevEndsWithHasanta) mapped.append(HASANTA)
                    mapped.append('\u09AC')
                }
                '\u00D2' -> mapped.append('\u201C') // Ò -> “
                '\u00D3' -> mapped.append('\u201D') // Ó -> ”
                '\u00D4' -> mapped.append('\u2018') // Ô -> ‘
                '\u00D5' -> mapped.append('\u2019') // Õ -> ’

                // Latin-1 Supplement (0xA1..0xFF) Bijoy Ligatures & Phalas
                '\u00A1' -> { // ¡ -> ্ব (e.g., ZË¡ -> তত্ত্ব)
                    if (!prevEndsWithHasanta) mapped.append(HASANTA)
                    mapped.append('\u09AC')
                }
                '\u00A2' -> { // ¢ -> ভ (e.g., m¤¢e -> সম্ভব)
                    if (!prevEndsWithHasanta) mapped.append(HASANTA)
                    mapped.append('\u09AD')
                }
                '\u00A3' -> { // £ -> ভ্র (e.g., m¤£všÍ -> সম্ভ্রান্ত)
                    if (!prevEndsWithHasanta) mapped.append(HASANTA)
                    mapped.append("\u09AD\u09CD\u09B0")
                }
                '\u00A4' -> mapped.append("\u09AE\u09CD") // ¤ -> ম্
                '\u00A5' -> { // ¥ -> ্ম (ma-phala)
                    if (!prevEndsWithHasanta) mapped.append(HASANTA)
                    mapped.append('\u09AE')
                }
                '\u00A6' -> { // ¦ -> ্ব (ba-phala, e.g., wek¦ -> বিশ্ব)
                    if (!prevEndsWithHasanta) mapped.append(HASANTA)
                    mapped.append('\u09AC')
                }
                '\u00A7' -> { // § -> ্ম / ম (e.g., m¤§vb -> সম্মান)
                    if (!prevEndsWithHasanta) mapped.append(HASANTA)
                    mapped.append('\u09AE')
                }
                '\u00A8' -> { // ¨ -> ্য (ja-phala)
                    if (!prevEndsWithHasanta) mapped.append(HASANTA)
                    mapped.append('\u09AF')
                }
                '\u00AA', '\u00AB', '\u00D6' -> { // ª, «, Ö -> ্র (ra-phala)
                    if (!prevEndsWithHasanta) mapped.append(HASANTA)
                    mapped.append('\u09B0')
                }
                '\u00AC' -> { // ¬ -> ্ল (e.g., K¬všÍ -> ক্লান্ত)
                    if (!prevEndsWithHasanta) mapped.append(HASANTA)
                    mapped.append('\u09B2')
                }
                '\u00AE' -> mapped.append("\u09B7\u09CD") // ® -> ষ্ (e.g., cwi®‹vi -> পরিষ্কার)
                '\u00AF' -> mapped.append("\u09B8\u09CD") // ¯ -> স্ (e.g., ¯‹zj -> স্কুল)
                '\u00B0' -> mapped.append("\u0995\u09CD\u0995") // ° -> ক্ক
                '\u00B1' -> mapped.append("\u0995\u09CD\u099F") // ± -> ক্ট
                '\u00B2' -> mapped.append("\u0995\u09CD\u09AC") // ² -> ক্ব
                '\u00B3' -> mapped.append("\u0995\u09CD\u09A4") // ³ -> ক্ত
                '\u00B4' -> mapped.append("\u0995\u09CD\u09A4\u09CD\u09B0") // ´ -> ক্ত্র
                '\u00B5' -> mapped.append("\u0995\u09CD\u09B0") // µ -> ক্র
                '\u00B6' -> mapped.append("\u0995\u09CD\u09B2") // ¶ -> ক্ল
                '\u00B7' -> mapped.append("\u0995\u09CD\u09B8") // · -> ক্স
                '\u00B8' -> mapped.append("\u0997\u09C1") // ¸ -> গু
                '\u00B9' -> mapped.append("\u0997\u09CD\u09A7") // ¹ -> গ্ধ
                '\u00BA' -> mapped.append("\u0997\u09CD\u09AE") // º -> গ্ম
                '\u00BC' -> mapped.append("\u0999\u09CD\u0995") // ¼ -> ঙ্ক
                '\u00BD' -> mapped.append("\u0999\u09CD\u0997") // ½ -> ঙ্গ
                '\u00BE' -> mapped.append("\u099C\u09CD\u099C") // ¾ -> জ্জ
                '\u00BF' -> { // ¿ -> ত্র (e.g., gš¿ -> মন্ত্র)
                    if (prevEndsWithHasanta) {
                        mapped.append("\u09A4\u09CD\u09B0")
                    } else {
                        mapped.append("\u09A4\u09CD\u09B0")
                    }
                }
                '\u00C0' -> mapped.append("\u099A\u09CD\u099A") // À -> চ্চ
                '\u00C1' -> mapped.append("\u099C\u09CD\u099E") // Á -> জ্ঞ
                '\u00C2' -> mapped.append("\u099C\u09CD\u09AC") // Â -> জ্ব
                '\u00C3' -> mapped.append("\u099E\u09CD\u099A") // Ã -> ঞ্চ
                '\u00C4' -> mapped.append("\u099E\u09CD\u099B") // Ä -> ঞ্ছ
                '\u00C5' -> mapped.append("\u099E\u09CD\u099C") // Å -> ঞ্জ
                '\u00C6' -> mapped.append("\u099F\u09CD\u099F") // Æ -> ট্ট
                '\u00C7' -> mapped.append("\u09A1\u09CD\u09A1") // Ç -> ড্ড
                '\u00C8' -> mapped.append("\u09A3\u09CD\u09A0") // È -> ণ্ঠ
                '\u00C9' -> mapped.append("\u09A3\u09CD\u09A1") // É -> ণ্ড
                '\u00CA' -> mapped.append("\u09A4\u09CD\u09A5") // Ê -> ত্থ
                '\u00CB' -> mapped.append("\u09A4\u09CD\u09A4") // Ë -> ত্ত
                '\u00CC' -> mapped.append("\u09A4\u09CD\u09A8") // Ì -> ত্ন
                '\u00CD' -> { // Í -> ত (after halant, e.g., šÍ -> ন্ত, ¯Í -> স্ত)
                    if (!prevEndsWithHasanta) mapped.append(HASANTA)
                    mapped.append('\u09A4')
                }
                '\u00CE' -> mapped.append("\u09A4\u09CD\u09B0") // Î -> ত্র
                '\u00CF' -> mapped.append("\u09A6\u09CD\u09A6") // Ï -> দ্দ
                '\u00D0' -> mapped.append("\u09A6\u09CD\u09AD") // Ð -> দ্ভ
                '\u00D1', '\u00D9' -> mapped.append("\u09A6\u09CD\u09AE") // Ñ, Ù -> দ্ম
                '\u00D7' -> mapped.append("\u09A6\u09CD\u09A7") // × -> দ্ধ
                '\u00D8' -> mapped.append("\u09A6\u09CD\u09AC") // Ø -> দ্ব
                '\u00DA' -> mapped.append("\u09A8\u09CD\u099F") // Ú -> ন্ট
                '\u00DB' -> mapped.append("\u09A8\u09CD\u09A6") // Û -> ন্দ
                '\u00DC' -> mapped.append("\u09A8\u09CD\u09A7") // Ü -> ন্ধ
                '\u00DD' -> mapped.append("\u09A8\u09CD\u09AC") // Ý -> ন্ব
                '\u00DE' -> mapped.append("\u09AA\u09CD\u099F") // Þ -> প্ট
                '\u00DF' -> mapped.append("\u09AA\u09CD\u09A4") // ß -> প্ত
                '\u00E0' -> mapped.append("\u09AA\u09CD\u09AA") // à -> প্প
                '\u00E1' -> mapped.append("\u09AA\u09CD\u09B2") // á -> প্ল
                '\u00E2' -> mapped.append("\u09AA\u09CD\u09B8") // â -> প্স
                '\u00E3' -> mapped.append("\u09AC\u09CD\u09A6") // ã -> ব্দ
                '\u00E4' -> mapped.append("\u09AC\u09CD\u09A7") // ä -> ব্ধ
                '\u00E5' -> mapped.append("\u09AD\u09CD\u09B0") // å -> ভ্র
                '\u00E7' -> mapped.append("\u09AE\u09CD\u09B0") // ç -> ম্র
                '\u00E8' -> { // è -> ণ (e.g., ®è -> ষ্ণ)
                    if (!prevEndsWithHasanta) mapped.append(HASANTA)
                    mapped.append('\u09A3')
                }
                '\u00E9' -> mapped.append("\u09B2\u09CD\u0995") // é -> ল্ক
                '\u00EA' -> mapped.append("\u09B2\u09CD\u09AA") // ê -> ল্প
                '\u00EB' -> mapped.append("\u09B2\u09CD\u09B2") // ë -> ল্ল
                '\u00EC' -> mapped.append("\u09B2\u09CD\u09AE") // ì -> ল্ম
                '\u00ED' -> mapped.append("\u09B6\u09CD\u099A") // í -> শ্চ
                '\u00EE' -> mapped.append("\u09B9\u09C1") // î -> হু
                '\u00EF' -> mapped.append("\u09B6\u09C1") // ï -> শু
                '\u00F0' -> mapped.append("\u09B6\u09CD\u09AC") // ð -> শ্ব
                '\u00F1' -> mapped.append("\u09B7\u09CD\u0995") // ñ -> ষ্ক
                '\u00F2' -> mapped.append("\u09B7\u09CD\u0995\u09CD\u09B0") // ò -> ষ্ক্র
                '\u00F3' -> mapped.append("\u09B7\u09CD\u099F") // ó -> ষ্ট
                '\u00F4' -> mapped.append("\u09B7\u09CD\u09A0") // ô -> ষ্ঠ
                '\u00F5' -> mapped.append("\u09B7\u09CD\u09A3") // õ -> ষ্ণ
                '\u00F6' -> mapped.append("\u09B7\u09CD\u09AB") // ö -> ষ্ফ
                '\u00F7' -> mapped.append("\u09B8\u09CD\u0995") // ÷ -> স্ক
                '\u00F8' -> mapped.append("\u09B8\u09CD\u099F") // ø -> স্ট
                '\u00F9' -> mapped.append("\u09B8\u09CD\u09AB") // ù -> স্ফ
                '\u00FA' -> { // ú -> প (e.g., m¤úwË -> সম্পত্তি)
                    if (!prevEndsWithHasanta) mapped.append(HASANTA)
                    mapped.append('\u09AA')
                }
                '\u00FB' -> mapped.append("\u09B9\u09C3") // û -> হৃ
                '\u00FC' -> mapped.append("\u09B9\u09CD\u09AE") // ü -> হ্ম
                '\u00FD' -> mapped.append("\u09B9\u09CD\u09A8") // ý -> হ্ন
                '\u00FE' -> mapped.append("\u09B9\u09CD\u09B2") // þ -> হ্ল
                '\u00FF' -> mapped.append("\u0995\u09CD\u09B7") // ÿ -> ক্ষ

                else -> mapped.append(ch)
            }
            i++
        }

        // Step 2: Move pre-base vowel markers (PRE_I, PRE_E, PRE_OI) past the following consonant cluster
        val afterPreBase = reorderPreBaseVowels(mapped.toString())

        // Step 3: Move REPH_MARK before its preceding consonant cluster (skipping vowel signs between C and REPH)
        val afterReph = reorderRephMarks(afterPreBase)

        // Step 4: Combine composite vowel glyphs & normalize
        return afterReph
            .replace("\u0985\u09BE", "\u0986") // অ + া -> আ
            .replace("\u09C7\u09BE", "\u09CB") // ে + া -> ো
            .replace("\u09C7\u09D7", "\u09CC") // ে + ৗ -> ৌ
            .replace("\u09CD\u09CD", "\u09CD")
    }

    private fun isBengaliConsonant(ch: Char): Boolean {
        val code = ch.code
        return (code in 0x0995..0x09B9) || (code in 0x09DC..0x09DF)
    }

    private fun isBengaliVowelSign(ch: Char): Boolean {
        val code = ch.code
        return (code in 0x09BE..0x09CC) || code == 0x09D7 || code == 0x09E2 || code == 0x09E3
    }

    private fun preBaseToUnicode(marker: Char): Char = when (marker) {
        PRE_I -> '\u09BF'
        PRE_E -> '\u09C7'
        PRE_OI -> '\u09C8'
        else -> marker
    }

    private fun reorderPreBaseVowels(src: String): String {
        val chars = src.toMutableList()
        var idx = 0
        while (idx < chars.size) {
            val c = chars[idx]
            if (c == PRE_I || c == PRE_E || c == PRE_OI) {
                val realVowel = preBaseToUnicode(c)
                var end = idx + 1
                if (end < chars.size && isBengaliConsonant(chars[end])) {
                    end++
                    if (end < chars.size && chars[end] == NUKTA) end++
                    while (end + 1 < chars.size && chars[end] == HASANTA && isBengaliConsonant(chars[end + 1])) {
                        end += 2
                        if (end < chars.size && chars[end] == NUKTA) end++
                    }
                    // Move vowel marker to `end` (right after the consonant cluster)
                    chars.removeAt(idx)
                    chars.add(end - 1, realVowel)
                    idx = end
                    continue
                } else {
                    chars[idx] = realVowel
                }
            }
            idx++
        }
        return chars.joinToString("")
    }

    private fun reorderRephMarks(src: String): String {
        val out = StringBuilder(src.length + 8)
        for (ch in src) {
            if (ch != REPH_MARK) {
                out.append(ch)
            } else {
                // Scan backwards over any vowel signs, then over the preceding consonant cluster
                var pos = out.length
                while (pos > 0 && isBengaliVowelSign(out[pos - 1])) {
                    pos--
                }
                if (pos > 0 && isBengaliConsonant(out[pos - 1])) {
                    pos--
                    while (pos >= 2 && out[pos - 1] == HASANTA && isBengaliConsonant(out[pos - 2])) {
                        pos -= 2
                    }
                    out.insert(pos, "\u09B0\u09CD")
                } else {
                    out.append("\u09B0\u09CD")
                }
            }
        }
        return out.toString()
    }

    /**
     * Lightweight DOM script for WebView pages & HTML Previews that render text using legacy Bijoy fonts
     * (SutonnyMJ / Bijoy / *MJ). Converts only text nodes whose computed/inline font-family is a Bijoy font.
     */
    val BIJOY_WEB_DOM_CONVERTER_JS: String = """
        (function() {
            try {
                if (location.hostname === 'challenges.cloudflare.com' ||
                    location.pathname.indexOf('/cdn-cgi/') === 0 ||
                    location.search.indexOf('__cf_chl_') !== -1 ||
                    !!window._cf_chl_opt ||
                    !!document.getElementById('cf-turnstile') ||
                    !!document.getElementById('challenge-form')) {
                    return;
                }
                var KNOWN_UNICODE = /(nikosh|kalpurush|solaimanlipi|siyamrupali|siyam rupali|vrinda|shonar bangla|noto sans bengali|noto serif bengali|hind siliguri|tiro bangla|lohit bengali|adorsholipi|unicode)/i;
                var BIJOY_FONT_RE = /(sutonny|bijoy|tonny|dhanshiri|kiron|chandraboti|nandini|sulekha|chaya|rupsha|prothoma|moinamoti|modhumoti|kopotakkho|amarbangla|bangsee|boishakhi|\b[a-z]+o?mj\b)/i;
                function isBijoyFont(ff) {
                    if (!ff) return false;
                    if (KNOWN_UNICODE.test(ff)) return false;
                    return BIJOY_FONT_RE.test(ff);
                }
                var PRE_I = '\uE001', PRE_E = '\uE002', PRE_OI = '\uE003', REPH = '\uE004', HAS = '\u09CD', NUK = '\u09BC';
                function isCons(c) { var k = c.charCodeAt(0); return (k >= 0x0995 && k <= 0x09B9) || (k >= 0x09DC && k <= 0x09DF); }
                function isVowSign(c) { var k = c.charCodeAt(0); return (k >= 0x09BE && k <= 0x09CC) || k === 0x09D7 || k === 0x09E2 || k === 0x09E3; }
                var MAP = {
                    B:'\u0987',C:'\u0988',D:'\u0989',E:'\u098A',F:'\u098B',G:'\u098F',H:'\u0990',I:'\u0993',J:'\u0994',
                    K:'\u0995',L:'\u0996',M:'\u0997',N:'\u0998',O:'\u0999',P:'\u099A',Q:'\u099B',R:'\u099C',S:'\u099D',T:'\u099E',
                    U:'\u099F',V:'\u09A0',W:'\u09A1',X:'\u09A2',Y:'\u09A3',Z:'\u09A4',_:'\u09A5','`':'\u09A6',a:'\u09A7',b:'\u09A8',
                    c:'\u09AA',d:'\u09AB',e:'\u09AC',f:'\u09AD',g:'\u09AE',h:'\u09AF',i:'\u09B0',j:'\u09B2',k:'\u09B6',l:'\u09B7',
                    m:'\u09B8',n:'\u09B9',o:'\u09DC',p:'\u09DD',q:'\u09DF',r:'\u09CE',s:'\u0982',t:'\u0983',u:'\u0981',
                    '0':'\u09E6','1':'\u09E7','2':'\u09E8','3':'\u09E9','4':'\u09EA','5':'\u09EB','6':'\u09EC','7':'\u09ED','8':'\u09EE','9':'\u09EF',
                    v:'\u09BE',x:'\u09C0',y:'\u09C1',z:'\u09C1','\u201A':'\u09C1','\u0192':'\u09C1','\u00E6':'\u09C1','~':'\u09C2',
                    '\u201E':'\u09C3','\u2026':'\u09C3','\u0160':'\u09D7','\u0152':'\u09D7','|':'\u0964',
                    '\u2039':'\u0995','\u201D':'\u099A\u09CD','\u00A4':'\u09AE\u09CD','\u00AE':'\u09B7\u09CD','\u00AF':'\u09B8\u09CD',
                    '\u00B0':'\u0995\u09CD\u0995','\u00B1':'\u0995\u09CD\u099F','\u00B2':'\u0995\u09CD\u09AC','\u00B3':'\u0995\u09CD\u09A4',
                    '\u00B4':'\u0995\u09CD\u09A4\u09CD\u09B0','\u00B5':'\u0995\u09CD\u09B0','\u00B6':'\u0995\u09CD\u09B2','\u00B7':'\u0995\u09CD\u09B8',
                    '\u00B8':'\u0997\u09C1','\u00B9':'\u0997\u09CD\u09A7','\u00BA':'\u0997\u09CD\u09AE','\u00BC':'\u0999\u09CD\u0995','\u00BD':'\u0999\u09CD\u0997',
                    '\u00BE':'\u099C\u09CD\u099C','\u00BF':'\u09A4\u09CD\u09B0','\u00C0':'\u099A\u09CD\u099A','\u00C1':'\u099C\u09CD\u099E',
                    '\u00C2':'\u099C\u09CD\u09AC','\u00C3':'\u099E\u09CD\u099A','\u00C4':'\u099E\u09CD\u099B','\u00C5':'\u099E\u09CD\u099C',
                    '\u00C6':'\u099F\u09CD\u099F','\u00C7':'\u09A1\u09CD\u09A1','\u00C8':'\u09A3\u09CD\u09A0','\u00C9':'\u09A3\u09CD\u09A1',
                    '\u00CA':'\u09A4\u09CD\u09A5','\u00CB':'\u09A4\u09CD\u09A4','\u00CC':'\u09A4\u09CD\u09A8','\u00CE':'\u09A4\u09CD\u09B0',
                    '\u00CF':'\u09A6\u09CD\u09A6','\u00D0':'\u09A6\u09CD\u09AD','\u00D1':'\u09A6\u09CD\u09AE','\u00D9':'\u09A6\u09CD\u09AE',
                    '\u00D7':'\u09A6\u09CD\u09A7','\u00D8':'\u09A6\u09CD\u09AC','\u00DA':'\u09A8\u09CD\u099F','\u00DB':'\u09A8\u09CD\u09A6',
                    '\u00DC':'\u09A8\u09CD\u09A7','\u00DD':'\u09A8\u09CD\u09AC','\u00DE':'\u09AA\u09CD\u099F','\u00DF':'\u09AA\u09CD\u09A4',
                    '\u00E0':'\u09AA\u09CD\u09AA','\u00E1':'\u09AA\u09CD\u09B2','\u00E2':'\u09AA\u09CD\u09B8','\u00E3':'\u09AC\u09CD\u09A6',
                    '\u00E4':'\u09AC\u09CD\u09A7','\u00E5':'\u09AD\u09CD\u09B0','\u00E7':'\u09AE\u09CD\u09B0','\u00E9':'\u09B2\u09CD\u0995',
                    '\u00EA':'\u09B2\u09CD\u09AA','\u00EB':'\u09B2\u09CD\u09B2','\u00EC':'\u09B2\u09CD\u09AE','\u00ED':'\u09B6\u09CD\u099A',
                    '\u00EE':'\u09B9\u09C1','\u00EF':'\u09B6\u09C1','\u00F0':'\u09B6\u09CD\u09AC','\u00F1':'\u09B7\u09CD\u0995',
                    '\u00F2':'\u09B7\u09CD\u0995\u09CD\u09B0','\u00F3':'\u09B7\u09CD\u099F','\u00F4':'\u09B7\u09CD\u09A0','\u00F5':'\u09B7\u09CD\u09A3',
                    '\u00F6':'\u09B7\u09CD\u09AB','\u00F7':'\u09B8\u09CD\u0995','\u00F8':'\u09B8\u09CD\u099F','\u00F9':'\u09B8\u09CD\u09AB',
                    '\u00FB':'\u09B9\u09C3','\u00FC':'\u09B9\u09CD\u09AE','\u00FD':'\u09B9\u09CD\u09A8','\u00FE':'\u09B9\u09CD\u09B2',
                    '\u00FF':'\u0995\u09CD\u09B7','\u00D2':'\u201C','\u00D3':'\u201D','\u00D4':'\u2018','\u00D5':'\u2019'
                };
                var HAL_SUB = {
                    '^':'\u09AC','\u00A1':'\u09AC','\u00A2':'\u09AD','\u00A3':'\u09AD\u09CD\u09B0','\u00A5':'\u09AE',
                    '\u00A6':'\u09AC','\u00A7':'\u09AE','\u00A8':'\u09AF','\u00AA':'\u09B0','\u00AB':'\u09B0',
                    '\u00D6':'\u09B0','\u00AC':'\u09B2','\u00CD':'\u09A4','\u00E8':'\u09A3','\u00FA':'\u09AA',
                    '\u0153':'\u09A8','\u2018':'\u09A4\u09C1','\u2019':'\u09A5','\u0178':'\u09AC'
                };
                function convertBijoy(str) {
                    if (!str || /[\u0980-\u09FF]/.test(str)) return str;
                    var out = [];
                    for (var idx = 0; idx < str.length; idx++) {
                        var ch = str[idx];
                        var prevHas = out.length > 0 && out[out.length - 1] === HAS;
                        if (ch === 'w') out.push(PRE_I);
                        else if (ch === '\u2020' || ch === '\u2021') out.push(PRE_E);
                        else if (ch === '\u2030' || ch === '\u02C6') out.push(PRE_OI);
                        else if (ch === '\u00A9') out.push(REPH);
                        else if (ch === 'A') {
                            if (str[idx + 1] === 'v') { out.push('\u0986'); idx++; } else out.push('\u0985');
                        } else if (ch === '&') {
                            if (!prevHas) out.push(HAS);
                        } else if (ch === '\u0161' || ch === '\u203A') {
                            out.push('\u09A8', HAS);
                        } else if ((ch === '\u2013' || ch === '\u2014') && prevHas) {
                            out.push('\u09A4');
                        } else if (HAL_SUB[ch]) {
                            if (!prevHas) out.push(HAS);
                            var sub = HAL_SUB[ch];
                            for (var s = 0; s < sub.length; s++) out.push(sub[s]);
                        } else if (MAP[ch]) {
                            var m = MAP[ch];
                            for (var t = 0; t < m.length; t++) out.push(m[t]);
                        } else {
                            out.push(ch);
                        }
                    }
                    for (var p = 0; p < out.length; p++) {
                        var c = out[p];
                        if (c === PRE_I || c === PRE_E || c === PRE_OI) {
                            var rv = c === PRE_I ? '\u09BF' : (c === PRE_E ? '\u09C7' : '\u09C8');
                            var end = p + 1;
                            if (end < out.length && isCons(out[end])) {
                                end++;
                                if (end < out.length && out[end] === NUK) end++;
                                while (end + 1 < out.length && out[end] === HAS && isCons(out[end + 1])) {
                                    end += 2;
                                    if (end < out.length && out[end] === NUK) end++;
                                }
                                out.splice(p, 1);
                                out.splice(end - 1, 0, rv);
                                p = end - 1;
                            } else {
                                out[p] = rv;
                            }
                        }
                    }
                    var res = [];
                    for (var q = 0; q < out.length; q++) {
                        if (out[q] !== REPH) res.push(out[q]);
                        else {
                            var pos = res.length;
                            while (pos > 0 && isVowSign(res[pos - 1])) pos--;
                            if (pos > 0 && isCons(res[pos - 1])) {
                                pos--;
                                while (pos >= 2 && res[pos - 1] === HAS && isCons(res[pos - 2])) pos -= 2;
                                res.splice(pos, 0, '\u09B0', HAS);
                            } else res.push('\u09B0', HAS);
                        }
                    }
                    return res.join('').replace(/\u0985\u09BE/g, '\u0986').replace(/\u09C7\u09BE/g, '\u09CB').replace(/\u09C7\u09D7/g, '\u09CC');
                }
                function processRoot(root) {
                    if (!root || !document.createTreeWalker) return;
                    var walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, null, false);
                    var node;
                    while ((node = walker.nextNode())) {
                        var parent = node.parentElement;
                        if (!parent) continue;
                        var tag = parent.tagName;
                        if (tag === 'SCRIPT' || tag === 'STYLE' || tag === 'TEXTAREA' || tag === 'INPUT' || tag === 'CODE' || tag === 'PRE') continue;
                        var ff = (parent.getAttribute('face') || parent.style.fontFamily || getComputedStyle(parent).fontFamily || '');
                        if (isBijoyFont(ff) && node.nodeValue && !/^\s*$/.test(node.nodeValue)) {
                            var converted = convertBijoy(node.nodeValue);
                            if (converted !== node.nodeValue) {
                                node.nodeValue = converted;
                                parent.style.fontFamily = 'Noto Sans Bengali, sans-serif';
                            }
                        }
                    }
                }
                processRoot(document.body || document.documentElement);
            } catch (_) {}
        })();
    """.trimIndent()
}
