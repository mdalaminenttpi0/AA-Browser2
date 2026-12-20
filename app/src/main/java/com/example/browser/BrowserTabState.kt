package com.example.browser

import android.graphics.Bitmap
import android.net.Uri
import android.util.Patterns
import com.example.adblock.BlockedRequestLog
import com.example.data.local.BookmarkEntity
import com.example.data.local.HistoryEntity
import com.example.data.prefs.SearchEngine
import java.net.URI
import java.net.URLEncoder
import java.util.UUID

const val HOME_URL = "aa://home"

enum class BrowserDestination {
    BROWSER,
    TAB_SWITCHER,
    DOWNLOADS,
    LIBRARY,
    SETTINGS,
    SAVED_PAGES,
    ADBLOCK_FILTERS,
    SITE_SETTINGS,
    USERSCRIPTS,
    PASSWORD_MANAGER,
    QR_SCANNER,
    READER_MODE,
    PAGE_SOURCE,
    EXTENSIONS,
    THEME_STUDIO,
    EQUALIZER_STUDIO,
    DOCUMENT_READER,
    HTML_PREVIEW
}

enum class ResourceCategory(val label: String) {
    MEDIA("Audio / Video"),
    IMAGE("Images"),
    SCRIPT("Scripts"),
    STYLE("Styles"),
    DOCUMENT("Links & Docs")
}

data class CapturedResource(
    val url: String,
    val category: ResourceCategory,
    val mimeHint: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

data class ReaderArticle(
    val title: String,
    val byline: String,
    val url: String,
    val paragraphs: List<String>
)

data class WebLoadError(
    val errorCode: Int,
    val description: String,
    val failingUrl: String
)

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val url: String = HOME_URL,
    val title: String = "New Tab",
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isIncognito: Boolean = false,
    val isDesktopMode: Boolean = true,
    val blockedCount: Int = 0,
    val blockedLogs: List<BlockedRequestLog> = emptyList(),
    val capturedResources: List<CapturedResource> = emptyList(),
    val favicon: Bitmap? = null,
    val hasRenderCrash: Boolean = false,
    val webError: WebLoadError? = null,
    val isElementPickerActive: Boolean = false,
    val isMuted: Boolean = false,
    val lastAccessedAt: Long = System.currentTimeMillis()
) {
    val isHome: Boolean get() = url == HOME_URL || url.isBlank()

    val displayHost: String
        get() = if (isHome) {
            "AA browse"
        } else {
            runCatching { Uri.parse(url).host?.removePrefix("www.") }
                .getOrNull()
                ?.takeIf { it.isNotBlank() } ?: url
        }

    val isSecure: Boolean get() = url.startsWith("https://", ignoreCase = true)
}

data class SpeedDialItem(
    val title: String,
    val url: String,
    val subtitle: String,
    val badgeLetter: String,
    val colorArgb: Long = 0L
)

data class SpeedDialSeedFolder(
    val title: String,
    val items: List<SpeedDialItem>
)

val DEFAULT_SPEED_DIAL_FOLDERS = listOf(
    SpeedDialSeedFolder(
        title = "Media",
        items = listOf(
            SpeedDialItem("YouTube", "https://www.youtube.com", "Videos", "Y", 0xFFFF0000),
            SpeedDialItem("Spotify", "https://open.spotify.com", "Music", "S", 0xFF1DB954),
            SpeedDialItem("Twitch", "https://www.twitch.tv", "Streams", "T", 0xFF9146FF),
            SpeedDialItem("SoundCloud", "https://soundcloud.com", "Audio", "C", 0xFFFF5500)
        )
    ),
    SpeedDialSeedFolder(
        title = "Tools",
        items = listOf(
            SpeedDialItem("Translate", "https://translate.google.com", "Languages", "G", 0xFF1A73E8),
            SpeedDialItem("Maps", "https://www.openstreetmap.org", "Open Maps", "M", 0xFF2E7D32),
            SpeedDialItem("Speedtest", "https://fast.com", "Internet Speed", "F", 0xFFE50914),
            SpeedDialItem("Archive", "https://web.archive.org", "Wayback", "A", 0xFF334155)
        )
    ),
    SpeedDialSeedFolder(
        title = "Learning",
        items = listOf(
            SpeedDialItem("Wikipedia", "https://en.wikipedia.org", "Encyclopedia", "W", 0xFF3366CC),
            SpeedDialItem("MDN Docs", "https://developer.mozilla.org", "Web Docs", "M", 0xFF111827),
            SpeedDialItem("Khan", "https://www.khanacademy.org", "Courses", "K", 0xFF14BF96),
            SpeedDialItem("Coursera", "https://www.coursera.org", "Study", "C", 0xFF0056D2)
        )
    ),
    SpeedDialSeedFolder(
        title = "Dev & Web",
        items = listOf(
            SpeedDialItem("GitHub", "https://github.com", "Code & Repos", "G", 0xFF24292E),
            SpeedDialItem("Hacker News", "https://news.ycombinator.com", "Tech Feed", "Y", 0xFFFF6600),
            SpeedDialItem("Chrome Store", "https://chromewebstore.google.com", "Extensions", "C", 0xFF0F9D58),
            SpeedDialItem("CodePen", "https://codepen.io", "Sandbox", "P", 0xFF0F172A)
        )
    )
)

val DEFAULT_SPEED_DIALS = listOf(
    SpeedDialItem("Google", "https://www.google.com", "Search", "G", 0xFF4285F4),
    SpeedDialItem("YouTube", "https://www.youtube.com", "Videos", "Y", 0xFFFF0000),
    SpeedDialItem("GitHub", "https://github.com", "Code & Repos", "G", 0xFF24292E),
    SpeedDialItem("DuckDuckGo", "https://duckduckgo.com", "Private Search", "D", 0xFFDE5833),
    SpeedDialItem("Wikipedia", "https://en.wikipedia.org", "Encyclopedia", "W", 0xFF3366CC),
    SpeedDialItem("Translate", "https://translate.google.com", "Translate", "T", 0xFF1A73E8),
    SpeedDialItem("WhatsApp", "https://web.whatsapp.com", "Messaging", "W", 0xFF25D366),
    SpeedDialItem("BBC News", "https://www.bbc.com/news", "World News", "B", 0xFFBB1919),
    SpeedDialItem("Chrome Store", "https://chromewebstore.google.com", "Extensions", "C", 0xFF0F9D58),
    SpeedDialItem("Gmail", "https://mail.google.com", "Email", "M", 0xFFEA4335),
    SpeedDialItem("Reddit", "https://www.reddit.com", "Communities", "R", 0xFFFF4500),
    SpeedDialItem("OpenMaps", "https://www.openstreetmap.org", "Open Maps", "O", 0xFF16A34A),
    SpeedDialItem("Chess.com", "https://www.chess.com", "Games", "C", 0xFF7FA650),
    SpeedDialItem("Hacker News", "https://news.ycombinator.com", "Tech Feed", "Y", 0xFFFF6600)
)

fun resolveInputToUrl(rawInput: String, searchEngine: SearchEngine): String {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return HOME_URL
    if (trimmed.equals(HOME_URL, ignoreCase = true)) return HOME_URL

    if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.startsWith("file://", ignoreCase = true)
    ) {
        return trimmed
    }

    val hasSpace = trimmed.contains(' ')
    val looksLikeHost = !hasSpace && (
        Patterns.WEB_URL.matcher(trimmed).matches() ||
            (trimmed.contains('.') && !trimmed.startsWith('.') && !trimmed.endsWith('.'))
        )

    return if (looksLikeHost) {
        "https://$trimmed"
    } else {
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        searchEngine.searchUrlTemplate.replace("%s", encoded)
    }
}

fun rewriteUrlForDesktopMode(url: String, desktopMode: Boolean): String {
    if (!desktopMode || url == HOME_URL || url.isBlank()) return url
    val parsed = runCatching { URI(url) }.getOrNull() ?: return url
    val scheme = parsed.scheme?.lowercase() ?: return url
    if (scheme != "http" && scheme != "https") return url
    val oldHost = parsed.host ?: return url
    val host = oldHost.lowercase()

    val newHost = when {
        host == "m.youtube.com" -> "www.youtube.com"
        host == "m.facebook.com" || host == "mbasic.facebook.com" || host == "touch.facebook.com" -> "www.facebook.com"
        host == "mobile.twitter.com" || host == "mobile.x.com" -> "x.com"
        host == "m.twitch.tv" -> "www.twitch.tv"
        host == "m.soundcloud.com" -> "soundcloud.com"
        host == "m.imdb.com" -> "www.imdb.com"
        host == "m.reddit.com" -> "www.reddit.com"
        host.endsWith(".m.wikipedia.org") -> host.replace(".m.wikipedia.org", ".wikipedia.org")
        host == "m.wikipedia.org" -> "en.wikipedia.org"
        else -> return url
    }
    val schemePrefixEnd = url.indexOf("://")
    if (schemePrefixEnd == -1) return url
    val authorityStart = schemePrefixEnd + 3
    val authorityEnd = url.indexOfAny(charArrayOf('/', '?', '#'), startIndex = authorityStart)
        .let { if (it == -1) url.length else it }
    val authority = url.substring(authorityStart, authorityEnd)
    val updatedAuthority = authority.replaceFirst(Regex("(?i)${Regex.escape(oldHost)}"), newHost)
    return url.substring(0, authorityStart) + updatedAuthority + url.substring(authorityEnd)
}

fun classifyResourceUrl(url: String): ResourceCategory {
    val lower = url.lowercase().substringBefore('?').substringBefore('#')
    return when {
        lower.endsWith(".mp4") || lower.endsWith(".m3u8") || lower.endsWith(".mpd") ||
            lower.endsWith(".webm") || lower.endsWith(".mp3") || lower.endsWith(".aac") ||
            lower.endsWith(".m4a") || lower.endsWith(".ogg") || lower.endsWith(".flac") ||
            lower.endsWith(".wav") -> ResourceCategory.MEDIA
        lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
            lower.endsWith(".webp") || lower.endsWith(".gif") || lower.endsWith(".svg") -> ResourceCategory.IMAGE
        lower.endsWith(".js") || lower.endsWith(".mjs") -> ResourceCategory.SCRIPT
        lower.endsWith(".css") -> ResourceCategory.STYLE
        else -> ResourceCategory.DOCUMENT
    }
}

fun normalizeCapturedResourceUrl(url: String): String {
    val lower = url.lowercase()
    if (!lower.contains("googlevideo.com/videoplayback")) return url
    val qIdx = url.indexOf('?')
    if (qIdx == -1) return url
    val base = url.substring(0, qIdx)
    val volatileKeys = setOf("range", "rn", "rbuf", "ump", "srfvp", "alr")
    val kept = url.substring(qIdx + 1)
        .split('&')
        .filter { param ->
            val key = param.substringBefore('=').lowercase()
            key.isNotEmpty() && key !in volatileKeys
        }
    return if (kept.isEmpty()) base else "$base?${kept.joinToString("&")}"
}

enum class SuggestionSource {
    BOOKMARK,
    HISTORY
}

data class OmniboxSuggestion(
    val title: String,
    val url: String,
    val source: SuggestionSource
)

fun computeOmniboxSuggestions(
    query: String,
    bookmarks: List<BookmarkEntity>,
    history: List<HistoryEntity>,
    limit: Int = 6
): List<OmniboxSuggestion> {
    val clean = query.trim().lowercase()
    val seenUrls = HashSet<String>()
    val results = mutableListOf<OmniboxSuggestion>()

    bookmarks.forEach { bm ->
        if (results.size >= limit) return@forEach
        val matches = clean.isEmpty() ||
            bm.title.lowercase().contains(clean) ||
            bm.url.lowercase().contains(clean)
        if (matches && seenUrls.add(bm.url)) {
            results.add(
                OmniboxSuggestion(
                    title = bm.title.ifBlank { bm.url },
                    url = bm.url,
                    source = SuggestionSource.BOOKMARK
                )
            )
        }
    }

    history.forEach { h ->
        if (results.size >= limit) return@forEach
        val matches = clean.isEmpty() ||
            h.title.lowercase().contains(clean) ||
            h.url.lowercase().contains(clean)
        if (matches && seenUrls.add(h.url)) {
            results.add(
                OmniboxSuggestion(
                    title = h.title.ifBlank { h.url },
                    url = h.url,
                    source = SuggestionSource.HISTORY
                )
            )
        }
    }

    return results
}

data class VisibleTabStripSlice(
    val visibleTabs: List<BrowserTab>,
    val overflowCount: Int
)

fun computeVisibleTabStrip(
    tabs: List<BrowserTab>,
    activeTabId: String,
    maxVisibleTabs: Int
): VisibleTabStripSlice {
    if (tabs.isEmpty() || maxVisibleTabs <= 0 || tabs.size <= maxVisibleTabs) {
        return VisibleTabStripSlice(visibleTabs = tabs, overflowCount = 0)
    }
    val activeIdx = tabs.indexOfFirst { it.id == activeTabId }.let { if (it >= 0) it else tabs.lastIndex }
    val half = maxVisibleTabs / 2
    val maxStart = (tabs.size - maxVisibleTabs).coerceAtLeast(0)
    val start = (activeIdx - half).coerceIn(0, maxStart)
    return VisibleTabStripSlice(
        visibleTabs = tabs.subList(start, start + maxVisibleTabs),
        overflowCount = tabs.size - maxVisibleTabs
    )
}

fun <T> moveItemInList(items: List<T>, fromIndex: Int, toIndex: Int): List<T> {
    if (items.size <= 1) return items
    if (fromIndex !in items.indices) return items
    val clampedTarget = toIndex.coerceIn(0, items.lastIndex)
    if (fromIndex == clampedTarget) return items
    val mutable = items.toMutableList()
    val moved = mutable.removeAt(fromIndex)
    mutable.add(clampedTarget, moved)
    return mutable
}

fun moveTabInList(tabs: List<BrowserTab>, tabId: String, targetIndex: Int): List<BrowserTab> {
    val fromIndex = tabs.indexOfFirst { it.id == tabId }
    if (fromIndex == -1) return tabs
    return moveItemInList(tabs, fromIndex, targetIndex)
}
