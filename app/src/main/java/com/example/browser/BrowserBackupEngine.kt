package com.example.browser

import com.example.data.local.BookmarkEntity
import com.example.data.local.CosmeticRuleEntity
import com.example.data.local.CustomAdRuleEntity
import com.example.data.local.HistoryEntity
import com.example.data.local.SavedCredentialEntity
import com.example.data.local.ShortcutEntity
import com.example.data.local.SiteSettingEntity
import com.example.data.local.UserscriptEntity
import com.example.data.prefs.AnimationStyle
import com.example.data.prefs.BrowserIconEffect
import com.example.data.prefs.BrowserSettings
import com.example.data.prefs.CornerStyle
import com.example.data.prefs.DnsProvider
import com.example.data.prefs.SearchEngine
import com.example.data.prefs.TextStyleOption
import com.example.data.prefs.ThemeAccent
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.WallpaperStyle
import com.example.audio.AudioDspMath
import com.example.audio.AudioEffectConfig
import com.example.audio.DEFAULT_SPEAKER_MASK
import com.example.audio.EqBandCount
import com.example.audio.ReverbRoom
import com.example.audio.clampEffectUnit
import com.example.data.prefs.clampSurfaceOpacity
import com.example.data.prefs.clampUiTextScale
import com.example.data.prefs.clampWallpaperBlur
import com.example.data.prefs.clampWallpaperDim
import com.example.data.prefs.clampWebTextZoom
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class BackupCategory(val label: String, val subtitle: String) {
    BOOKMARKS("Bookmarks", "Saved web bookmarks & URLs"),
    SPEED_DIAL("Speed Dial", "Home screen shortcuts & folders"),
    PASSWORDS("Saved Passwords", "Site logins & autofill credentials"),
    SETTINGS("Browser Settings", "Theme, layout, ad-block, DNS & defaults"),
    HISTORY("Browsing History", "Recently visited pages"),
    USERSCRIPTS("Userscripts", "Custom page JavaScript snippets"),
    AD_RULES("Custom Ad Rules", "Blocked & allowlisted URL patterns"),
    SITE_SETTINGS("Site Settings", "Per-site JS, desktop & ad overrides"),
    COSMETIC_RULES("Hidden Elements", "Custom CSS element-hiding rules")
}

enum class BackupFileFormat(val label: String) {
    AA_BROWSE_JSON("AA browse Backup (.json)"),
    NETSCAPE_HTML("HTML Bookmarks (.html)"),
    PASSWORDS_CSV("Passwords CSV (.csv)")
}

enum class BackupImportMode(val label: String, val description: String) {
    MERGE("Merge with existing", "Keep current items and add new imported items without duplicates"),
    REPLACE("Replace existing", "Clear current items in selected categories before importing")
}

data class BackupExportSnapshot(
    val exportedAtMs: Long = System.currentTimeMillis(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val shortcuts: List<ShortcutEntity> = emptyList(),
    val credentials: List<SavedCredentialEntity> = emptyList(),
    val history: List<HistoryEntity> = emptyList(),
    val userscripts: List<UserscriptEntity> = emptyList(),
    val customAdRules: List<CustomAdRuleEntity> = emptyList(),
    val siteSettings: List<SiteSettingEntity> = emptyList(),
    val cosmeticRules: List<CosmeticRuleEntity> = emptyList(),
    val settings: BrowserSettings? = null
)

data class ParsedBackupData(
    val format: BackupFileFormat,
    val schemaVersion: Int = 1,
    val exportedAtMs: Long = 0L,
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val shortcuts: List<ShortcutEntity> = emptyList(),
    val credentials: List<SavedCredentialEntity> = emptyList(),
    val history: List<HistoryEntity> = emptyList(),
    val userscripts: List<UserscriptEntity> = emptyList(),
    val customAdRules: List<CustomAdRuleEntity> = emptyList(),
    val siteSettings: List<SiteSettingEntity> = emptyList(),
    val cosmeticRules: List<CosmeticRuleEntity> = emptyList(),
    val settings: BrowserSettings? = null
) {
    fun availableCategories(): Set<BackupCategory> = buildSet {
        if (bookmarks.isNotEmpty()) add(BackupCategory.BOOKMARKS)
        if (shortcuts.isNotEmpty()) add(BackupCategory.SPEED_DIAL)
        if (credentials.isNotEmpty()) add(BackupCategory.PASSWORDS)
        if (settings != null) add(BackupCategory.SETTINGS)
        if (history.isNotEmpty()) add(BackupCategory.HISTORY)
        if (userscripts.isNotEmpty()) add(BackupCategory.USERSCRIPTS)
        if (customAdRules.isNotEmpty()) add(BackupCategory.AD_RULES)
        if (siteSettings.isNotEmpty()) add(BackupCategory.SITE_SETTINGS)
        if (cosmeticRules.isNotEmpty()) add(BackupCategory.COSMETIC_RULES)
    }

    fun countFor(category: BackupCategory): Int = when (category) {
        BackupCategory.BOOKMARKS -> bookmarks.size
        BackupCategory.SPEED_DIAL -> shortcuts.size
        BackupCategory.PASSWORDS -> credentials.size
        BackupCategory.SETTINGS -> if (settings != null) 1 else 0
        BackupCategory.HISTORY -> history.size
        BackupCategory.USERSCRIPTS -> userscripts.size
        BackupCategory.AD_RULES -> customAdRules.size
        BackupCategory.SITE_SETTINGS -> siteSettings.size
        BackupCategory.COSMETIC_RULES -> cosmeticRules.size
    }

    fun totalItemCount(): Int = BackupCategory.entries.sumOf { countFor(it) }
}

data class BackupImportSummary(
    val importedCounts: Map<BackupCategory, Int>
) {
    val totalImported: Int get() = importedCounts.values.sum()

    fun formatMessage(): String {
        if (totalImported == 0) return "Nothing imported"
        val parts = BackupCategory.entries.mapNotNull { cat ->
            val count = importedCounts[cat] ?: 0
            if (count <= 0) null
            else if (cat == BackupCategory.SETTINGS) "Settings"
            else "$count ${cat.label.lowercase()}"
        }
        return "Imported ${parts.joinToString(", ")}"
    }
}

object BrowserBackupEngine {

    const val FORMAT_TAG = "aabrowse-backup"
    const val SCHEMA_VERSION = 1

    fun suggestedFileName(prefix: String, extension: String, nowMs: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(nowMs))
        return "${prefix}_$stamp.$extension"
    }

    fun exportToJson(
        snapshot: BackupExportSnapshot,
        categories: Set<BackupCategory> = BackupCategory.entries.toSet()
    ): String {
        val root = linkedMapOf<String, Any?>(
            "format" to FORMAT_TAG,
            "version" to SCHEMA_VERSION,
            "exportedAtMs" to snapshot.exportedAtMs
        )

        if (BackupCategory.BOOKMARKS in categories) {
            root["bookmarks"] = snapshot.bookmarks.map { bm ->
                linkedMapOf<String, Any?>(
                    "url" to bm.url,
                    "title" to bm.title,
                    "createdAt" to bm.createdAt
                )
            }
        }

        if (BackupCategory.SPEED_DIAL in categories) {
            var nextSyntheticId = 1L
            snapshot.shortcuts.forEach { sc ->
                if (sc.id >= nextSyntheticId) nextSyntheticId = sc.id + 1L
            }
            root["shortcuts"] = snapshot.shortcuts.map { sc ->
                val exportId = if (sc.id > 0L) sc.id else nextSyntheticId++
                linkedMapOf<String, Any?>(
                    "id" to exportId,
                    "title" to sc.title,
                    "url" to sc.url,
                    "isFolder" to sc.isFolder,
                    "parentFolderId" to sc.parentFolderId,
                    "colorArgb" to sc.colorArgb,
                    "sortOrder" to sc.sortOrder,
                    "createdAt" to sc.createdAt
                )
            }
        }

        if (BackupCategory.PASSWORDS in categories) {
            root["credentials"] = snapshot.credentials.map { cred ->
                linkedMapOf<String, Any?>(
                    "host" to cred.host,
                    "url" to cred.url,
                    "username" to cred.username,
                    "password" to cred.password,
                    "updatedAt" to cred.updatedAt
                )
            }
        }

        if (BackupCategory.HISTORY in categories) {
            root["history"] = snapshot.history.map { h ->
                linkedMapOf<String, Any?>(
                    "url" to h.url,
                    "title" to h.title,
                    "visitedAt" to h.visitedAt
                )
            }
        }

        if (BackupCategory.USERSCRIPTS in categories) {
            root["userscripts"] = snapshot.userscripts.map { u ->
                linkedMapOf<String, Any?>(
                    "name" to u.name,
                    "urlPattern" to u.urlPattern,
                    "scriptCode" to u.scriptCode,
                    "enabled" to u.enabled,
                    "createdAt" to u.createdAt
                )
            }
        }

        if (BackupCategory.AD_RULES in categories) {
            root["customAdRules"] = snapshot.customAdRules.map { r ->
                linkedMapOf<String, Any?>(
                    "pattern" to r.pattern,
                    "isWhitelist" to r.isWhitelist,
                    "createdAt" to r.createdAt
                )
            }
        }

        if (BackupCategory.SITE_SETTINGS in categories) {
            root["siteSettings"] = snapshot.siteSettings.map { s ->
                linkedMapOf<String, Any?>(
                    "host" to s.host,
                    "allowAds" to s.allowAds,
                    "jsEnabled" to s.jsEnabled,
                    "desktopMode" to s.desktopMode,
                    "forceContextMenu" to s.forceContextMenu,
                    "updatedAt" to s.updatedAt
                )
            }
        }

        if (BackupCategory.COSMETIC_RULES in categories) {
            root["cosmeticRules"] = snapshot.cosmeticRules.map { c ->
                linkedMapOf<String, Any?>(
                    "host" to c.host,
                    "cssSelector" to c.cssSelector,
                    "createdAt" to c.createdAt
                )
            }
        }

        if (BackupCategory.SETTINGS in categories && snapshot.settings != null) {
            root["settings"] = settingsToMap(snapshot.settings)
        }

        return SimpleJson.stringify(root, indent = 2)
    }

    fun exportBookmarksHtml(bookmarks: List<BookmarkEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("<!DOCTYPE NETSCAPE-Bookmark-file-1>")
        sb.appendLine("<!-- This is an automatically generated file.")
        sb.appendLine("     It will be read and overwritten.")
        sb.appendLine("     DO NOT EDIT! -->")
        sb.appendLine("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">")
        sb.appendLine("<TITLE>AA browse Bookmarks</TITLE>")
        sb.appendLine("<H1>Bookmarks</H1>")
        sb.appendLine("<DL><p>")
        sb.appendLine("    <DT><H3 FOLDED>AA browse Bookmarks</H3>")
        sb.appendLine("    <DL><p>")
        bookmarks.forEach { bm ->
            val addDateSec = (bm.createdAt / 1000L).coerceAtLeast(0L)
            sb.append("        <DT><A HREF=\"")
            sb.append(escapeHtmlAttr(bm.url))
            sb.append("\" ADD_DATE=\"")
            sb.append(addDateSec)
            sb.append("\">")
            sb.append(escapeHtmlText(bm.title.ifBlank { bm.url }))
            sb.appendLine("</A>")
        }
        sb.appendLine("    </DL><p>")
        sb.appendLine("</DL><p>")
        return sb.toString()
    }

    fun exportPasswordsCsv(credentials: List<SavedCredentialEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("name,url,username,password,note")
        credentials.forEach { cred ->
            val name = cred.host.ifBlank { extractHost(cred.url) ?: "Login" }
            val resolvedUrl = cred.url.ifBlank {
                if (cred.host.isNotBlank()) "https://${cred.host}" else ""
            }
            sb.append(escapeCsvCell(name)).append(',')
            sb.append(escapeCsvCell(resolvedUrl)).append(',')
            sb.append(escapeCsvCell(cred.username)).append(',')
            sb.append(escapeCsvCell(cred.password)).append(',')
            sb.append(escapeCsvCell(cred.host))
            sb.append('\n')
        }
        return sb.toString()
    }

    fun inspectAndParse(rawText: String, fileNameHint: String? = null): Result<ParsedBackupData> {
        val stripped = rawText.removePrefix("\uFEFF").trim()
        if (stripped.isEmpty()) {
            return Result.failure(IllegalArgumentException("The selected file is empty"))
        }

        val lowerHint = fileNameHint.orEmpty().lowercase(Locale.ROOT)
        return when {
            stripped.startsWith("{") -> parseJsonBackup(stripped)
            stripped.contains("<A ", ignoreCase = true) ||
                stripped.contains("NETSCAPE-Bookmark-file", ignoreCase = true) ||
                lowerHint.endsWith(".html") ||
                lowerHint.endsWith(".htm") -> parseBookmarksHtml(stripped)
            else -> parsePasswordsCsv(stripped)
        }.mapCatching { parsed ->
            if (parsed.totalItemCount() == 0) {
                error("No recognizable bookmarks, speed dials, passwords, or settings found in file")
            }
            parsed
        }
    }

    fun parseJsonBackup(jsonText: String): Result<ParsedBackupData> = runCatching {
        val parsed = SimpleJson.parse(jsonText) as? Map<*, *>
            ?: error("Backup JSON must be an object")

        val format = parsed["format"] as? String
        if (format != null && format != FORMAT_TAG) {
            error("Unsupported backup format: $format")
        }

        val version = (parsed["version"] as? Number)?.toInt() ?: SCHEMA_VERSION
        val exportedAtMs = (parsed["exportedAtMs"] as? Number)?.toLong() ?: 0L

        val bookmarks = asObjectList(parsed["bookmarks"]).mapNotNull { obj ->
            val url = (obj["url"] as? String)?.trim().orEmpty()
            if (url.isBlank()) return@mapNotNull null
            val title = (obj["title"] as? String)?.trim().orEmpty().ifBlank { url }
            val createdAt = (obj["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
            BookmarkEntity(url = url, title = title, createdAt = createdAt)
        }

        val shortcuts = asObjectList(parsed["shortcuts"]).mapNotNull { obj ->
            val id = (obj["id"] as? Number)?.toLong() ?: 0L
            val title = (obj["title"] as? String)?.trim().orEmpty()
            val url = (obj["url"] as? String)?.trim().orEmpty()
            val isFolder = (obj["isFolder"] as? Boolean) ?: false
            if (!isFolder && url.isBlank()) return@mapNotNull null
            if (isFolder && title.isBlank()) return@mapNotNull null
            val parentFolderId = (obj["parentFolderId"] as? Number)?.toLong()
            val colorArgb = (obj["colorArgb"] as? Number)?.toLong() ?: 0L
            val sortOrder = (obj["sortOrder"] as? Number)?.toInt() ?: 0
            val createdAt = (obj["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
            ShortcutEntity(
                id = id,
                title = title.ifBlank { url },
                url = if (isFolder) "" else url,
                isFolder = isFolder,
                parentFolderId = parentFolderId,
                colorArgb = colorArgb,
                sortOrder = sortOrder,
                createdAt = createdAt
            )
        }

        val credentials = asObjectList(parsed["credentials"]).mapNotNull { obj ->
            val username = (obj["username"] as? String)?.trim().orEmpty()
            val password = (obj["password"] as? String).orEmpty()
            val rawUrl = (obj["url"] as? String)?.trim().orEmpty()
            val rawHost = (obj["host"] as? String)?.trim().orEmpty()
            val host = normalizeHost(rawHost.ifBlank { extractHost(rawUrl).orEmpty() })
            if (password.isBlank() || (host.isBlank() && rawUrl.isBlank())) return@mapNotNull null
            val updatedAt = (obj["updatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
            SavedCredentialEntity(
                host = host.ifBlank { rawUrl },
                url = rawUrl.ifBlank { if (host.isNotBlank()) "https://$host" else "" },
                username = username,
                password = password,
                updatedAt = updatedAt
            )
        }

        val history = asObjectList(parsed["history"]).mapNotNull { obj ->
            val url = (obj["url"] as? String)?.trim().orEmpty()
            if (url.isBlank()) return@mapNotNull null
            val title = (obj["title"] as? String)?.trim().orEmpty().ifBlank { url }
            val visitedAt = (obj["visitedAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
            HistoryEntity(url = url, title = title, visitedAt = visitedAt)
        }

        val userscripts = asObjectList(parsed["userscripts"]).mapNotNull { obj ->
            val name = (obj["name"] as? String)?.trim().orEmpty()
            val code = (obj["scriptCode"] as? String).orEmpty()
            if (name.isBlank() || code.isBlank()) return@mapNotNull null
            val pattern = (obj["urlPattern"] as? String)?.trim().orEmpty().ifBlank { "*" }
            val enabled = (obj["enabled"] as? Boolean) ?: true
            val createdAt = (obj["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
            UserscriptEntity(
                name = name,
                urlPattern = pattern,
                scriptCode = code,
                enabled = enabled,
                createdAt = createdAt
            )
        }

        val adRules = asObjectList(parsed["customAdRules"]).mapNotNull { obj ->
            val pattern = (obj["pattern"] as? String)?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (pattern.isBlank()) return@mapNotNull null
            val isWhitelist = (obj["isWhitelist"] as? Boolean) ?: false
            val createdAt = (obj["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
            CustomAdRuleEntity(pattern = pattern, isWhitelist = isWhitelist, createdAt = createdAt)
        }

        val siteSettings = asObjectList(parsed["siteSettings"]).mapNotNull { obj ->
            val host = normalizeHost((obj["host"] as? String).orEmpty())
            if (host.isBlank()) return@mapNotNull null
            SiteSettingEntity(
                host = host,
                allowAds = (obj["allowAds"] as? Boolean) ?: false,
                jsEnabled = obj["jsEnabled"] as? Boolean,
                desktopMode = obj["desktopMode"] as? Boolean,
                forceContextMenu = obj["forceContextMenu"] as? Boolean,
                updatedAt = (obj["updatedAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }

        val cosmeticRules = asObjectList(parsed["cosmeticRules"]).mapNotNull { obj ->
            val host = normalizeHost((obj["host"] as? String).orEmpty())
            val selector = (obj["cssSelector"] as? String)?.trim().orEmpty()
            if (host.isBlank() || selector.isBlank()) return@mapNotNull null
            val createdAt = (obj["createdAt"] as? Number)?.toLong() ?: System.currentTimeMillis()
            CosmeticRuleEntity(host = host, cssSelector = selector, createdAt = createdAt)
        }

        val settingsMap = parsed["settings"] as? Map<*, *>
        val importedSettings = settingsMap?.let { mapToSettings(it) }

        ParsedBackupData(
            format = BackupFileFormat.AA_BROWSE_JSON,
            schemaVersion = version,
            exportedAtMs = exportedAtMs,
            bookmarks = bookmarks,
            shortcuts = shortcuts,
            credentials = credentials,
            history = history,
            userscripts = userscripts,
            customAdRules = adRules,
            siteSettings = siteSettings,
            cosmeticRules = cosmeticRules,
            settings = importedSettings
        )
    }

    fun parseBookmarksHtml(html: String): Result<ParsedBackupData> = runCatching {
        val anchorRegex = Regex(
            pattern = "<A\\b([^>]*)>(.*?)</A>",
            options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val hrefRegex = Regex("HREF\\s*=\\s*\"([^\"]*)\"|HREF\\s*=\\s*'([^']*)'", RegexOption.IGNORE_CASE)
        val addDateRegex = Regex("ADD_DATE\\s*=\\s*\"(\\d+)\"", RegexOption.IGNORE_CASE)

        val bookmarks = mutableListOf<BookmarkEntity>()
        val seenUrls = HashSet<String>()

        anchorRegex.findAll(html).forEach { match ->
            val attrs = match.groupValues[1]
            val rawTitle = unescapeHtml(match.groupValues[2].replace(Regex("<[^>]+>"), "")).trim()
            val hrefMatch = hrefRegex.find(attrs) ?: return@forEach
            val url = unescapeHtml(hrefMatch.groupValues[1].ifBlank { hrefMatch.groupValues[2] }).trim()
            if (url.isBlank() || url.startsWith("javascript:", ignoreCase = true)) return@forEach
            if (!seenUrls.add(url)) return@forEach

            val addDateSec = addDateRegex.find(attrs)?.groupValues?.getOrNull(1)?.toLongOrNull()
            val createdAt = if (addDateSec != null && addDateSec > 0L) {
                if (addDateSec < 10_000_000_000L) addDateSec * 1000L else addDateSec
            } else {
                System.currentTimeMillis()
            }
            bookmarks.add(
                BookmarkEntity(
                    url = url,
                    title = rawTitle.ifBlank { url },
                    createdAt = createdAt
                )
            )
        }

        if (bookmarks.isEmpty()) {
            error("No bookmarks found in HTML file")
        }

        ParsedBackupData(
            format = BackupFileFormat.NETSCAPE_HTML,
            bookmarks = bookmarks
        )
    }

    fun parsePasswordsCsv(csvText: String): Result<ParsedBackupData> = runCatching {
        val rows = DocumentParser.parseCsvText(csvText)
            .filter { row -> row.any { it.isNotBlank() } }
        if (rows.isEmpty()) error("CSV file has no rows")

        val headerLower = rows.first().map { it.trim().lowercase(Locale.ROOT) }
        val hasHeader = headerLower.any {
            it in setOf("url", "website", "host", "hostname", "origin", "username", "user", "email", "password")
        }

        val dataRows: List<List<String>>
        val nameCol: Int
        val urlCol: Int
        val userCol: Int
        val passCol: Int
        val noteCol: Int

        if (hasHeader) {
            dataRows = rows.drop(1)
            nameCol = headerLower.indexOfFirst { it == "name" || it == "title" || it == "site" }
            urlCol = headerLower.indexOfFirst { it in setOf("url", "website", "origin", "login_uri", "uri", "host", "hostname") }
            userCol = headerLower.indexOfFirst { it in setOf("username", "user", "email", "login_username", "account") }
            passCol = headerLower.indexOfFirst { it in setOf("password", "pass", "login_password", "secret") }
            noteCol = headerLower.indexOfFirst { it == "note" || it == "notes" || it == "host" }
            if (urlCol == -1 || passCol == -1) {
                error("CSV header must contain url and password columns")
            }
        } else {
            dataRows = rows
            val cols = rows.first().size
            when {
                cols >= 4 -> {
                    nameCol = 0; urlCol = 1; userCol = 2; passCol = 3; noteCol = if (cols >= 5) 4 else -1
                }
                cols == 3 -> {
                    nameCol = -1; urlCol = 0; userCol = 1; passCol = 2; noteCol = -1
                }
                else -> error("Expected Chrome/Firefox password CSV (url,username,password)")
            }
        }

        val credentials = dataRows.mapNotNull { row ->
            val rawUrl = row.getOrNull(urlCol)?.trim().orEmpty()
            val username = if (userCol >= 0) row.getOrNull(userCol)?.trim().orEmpty() else ""
            val password = row.getOrNull(passCol).orEmpty()
            val rawName = if (nameCol >= 0) row.getOrNull(nameCol)?.trim().orEmpty() else ""
            val rawNote = if (noteCol >= 0) row.getOrNull(noteCol)?.trim().orEmpty() else ""
            if (password.isBlank()) return@mapNotNull null

            val host = normalizeHost(
                extractHost(rawUrl)
                    ?: rawNote.takeIf { it.contains('.') }
                    ?: rawName.takeIf { it.contains('.') }
                    ?: rawUrl
            )
            if (host.isBlank() && rawUrl.isBlank()) return@mapNotNull null
            val resolvedUrl = when {
                rawUrl.startsWith("http://", true) || rawUrl.startsWith("https://", true) -> rawUrl
                host.isNotBlank() -> "https://$host"
                else -> rawUrl
            }
            SavedCredentialEntity(
                host = host.ifBlank { rawName.ifBlank { resolvedUrl } },
                url = resolvedUrl,
                username = username,
                password = password,
                updatedAt = System.currentTimeMillis()
            )
        }

        if (credentials.isEmpty()) {
            error("No valid password entries found in CSV")
        }

        ParsedBackupData(
            format = BackupFileFormat.PASSWORDS_CSV,
            credentials = credentials
        )
    }

    fun extractHost(url: String?): String? {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        return runCatching {
            URI(candidate).host?.lowercase(Locale.ROOT)?.removePrefix("www.")?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    fun normalizeHost(raw: String): String =
        raw.trim().lowercase(Locale.ROOT).removePrefix("www.")

    private fun settingsToMap(s: BrowserSettings): Map<String, Any?> = linkedMapOf(
        "themeMode" to s.themeMode.name,
        "oledBlackMode" to s.oledBlackMode,
        "themeAccent" to s.themeAccent.name,
        "customAccentArgb" to s.customAccentArgb,
        "wallpaperStyle" to s.wallpaperStyle.name,
        "wallpaperDim" to s.wallpaperDim.toDouble(),
        "wallpaperBlur" to s.wallpaperBlur.toDouble(),
        "animatedWallpaper" to s.animatedWallpaper,
        "animationStyle" to s.animationStyle.name,
        "iconEffect" to s.iconEffect.name,
        "uiTextScale" to s.uiTextScale.toDouble(),
        "webTextZoom" to s.webTextZoom,
        "textStyleOption" to s.textStyleOption.name,
        "cornerStyle" to s.cornerStyle.name,
        "surfaceOpacity" to s.surfaceOpacity.toDouble(),
        "bottomAddressBar" to s.bottomAddressBar,
        "singleLineToolbar" to s.singleLineToolbar,
        "showNavBack" to s.showNavBack,
        "showNavForward" to s.showNavForward,
        "showNavHome" to s.showNavHome,
        "showNavDownload" to s.showNavDownload,
        "searchEngine" to s.searchEngine.name,
        "adBlockEnabled" to s.adBlockEnabled,
        "cosmeticFilterEnabled" to s.cosmeticFilterEnabled,
        "javaScriptEnabled" to s.javaScriptEnabled,
        "forceDarkWebContent" to s.forceDarkWebContent,
        "desktopModeDefault" to s.desktopModeDefault,
        "backgroundPlayEnabled" to s.backgroundPlayEnabled,
        "forceContextMenuEnabled" to s.forceContextMenuEnabled,
        "captureMediaEnabled" to s.captureMediaEnabled,
        "dnsProvider" to s.dnsProvider.name,
        "customDnsUrl" to s.customDnsUrl,
        "allowlistedHosts" to s.allowlistedHosts.sorted(),
        "audioEffectConfig" to linkedMapOf<String, Any?>(
            "enabled" to s.audioEffectConfig.enabled,
            "bandCount" to s.audioEffectConfig.bandCount.count,
            "presetId" to s.audioEffectConfig.presetId,
            "bands20Db" to s.audioEffectConfig.bands20Db.map { it.toDouble() },
            "bassBoost" to s.audioEffectConfig.bassBoost.toDouble(),
            "virtualizer3D" to s.audioEffectConfig.virtualizer3D.toDouble(),
            "loudnessGain" to s.audioEffectConfig.loudnessGain.toDouble(),
            "reverbRoom" to s.audioEffectConfig.reverbRoom.name,
            "speakerMask" to s.audioEffectConfig.speakerMask,
            "customPresetsRaw" to AudioDspMath.encodeUserPresets(s.audioEffectConfig.customPresets)
        )
    )

    private fun mapToSettings(map: Map<*, *>): BrowserSettings {
        val defaults = BrowserSettings()
        fun str(key: String): String? = map[key] as? String
        fun bool(key: String, fallback: Boolean): Boolean = (map[key] as? Boolean) ?: fallback
        fun float(key: String, fallback: Float): Float = (map[key] as? Number)?.toFloat() ?: fallback
        fun int(key: String, fallback: Int): Int = (map[key] as? Number)?.toInt() ?: fallback
        fun long(key: String, fallback: Long): Long = (map[key] as? Number)?.toLong() ?: fallback

        val parsedWallpaper = str("wallpaperStyle")?.let { runCatching { WallpaperStyle.valueOf(it) }.getOrNull() }
            ?: defaults.wallpaperStyle
        val safeWallpaper = if (parsedWallpaper == WallpaperStyle.CUSTOM_PHOTO) {
            WallpaperStyle.DEFAULT_HERO
        } else {
            parsedWallpaper
        }

        val allowlist = (map["allowlistedHosts"] as? List<*>)
            ?.mapNotNull { (it as? String)?.trim()?.lowercase(Locale.ROOT)?.removePrefix("www.")?.takeIf { h -> h.isNotBlank() } }
            ?.toSet()
            ?: defaults.allowlistedHosts

        return BrowserSettings(
            themeMode = str("themeMode")?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: defaults.themeMode,
            oledBlackMode = bool("oledBlackMode", defaults.oledBlackMode),
            themeAccent = str("themeAccent")?.let { runCatching { ThemeAccent.valueOf(it) }.getOrNull() } ?: defaults.themeAccent,
            customAccentArgb = long("customAccentArgb", defaults.customAccentArgb),
            wallpaperStyle = safeWallpaper,
            customWallpaperPath = "",
            wallpaperDim = clampWallpaperDim(float("wallpaperDim", defaults.wallpaperDim)),
            wallpaperBlur = clampWallpaperBlur(float("wallpaperBlur", defaults.wallpaperBlur)),
            animatedWallpaper = bool("animatedWallpaper", defaults.animatedWallpaper),
            animationStyle = str("animationStyle")?.let { runCatching { AnimationStyle.valueOf(it) }.getOrNull() } ?: defaults.animationStyle,
            iconEffect = str("iconEffect")?.let { runCatching { BrowserIconEffect.valueOf(it) }.getOrNull() } ?: defaults.iconEffect,
            uiTextScale = clampUiTextScale(float("uiTextScale", defaults.uiTextScale)),
            webTextZoom = clampWebTextZoom(int("webTextZoom", defaults.webTextZoom)),
            textStyleOption = str("textStyleOption")?.let { runCatching { TextStyleOption.valueOf(it) }.getOrNull() } ?: defaults.textStyleOption,
            cornerStyle = str("cornerStyle")?.let { runCatching { CornerStyle.valueOf(it) }.getOrNull() } ?: defaults.cornerStyle,
            surfaceOpacity = clampSurfaceOpacity(float("surfaceOpacity", defaults.surfaceOpacity)),
            bottomAddressBar = bool("bottomAddressBar", defaults.bottomAddressBar),
            singleLineToolbar = bool("singleLineToolbar", defaults.singleLineToolbar),
            showNavBack = bool("showNavBack", defaults.showNavBack),
            showNavForward = bool("showNavForward", defaults.showNavForward),
            showNavHome = bool("showNavHome", defaults.showNavHome),
            showNavDownload = bool("showNavDownload", defaults.showNavDownload),
            searchEngine = str("searchEngine")?.let { runCatching { SearchEngine.valueOf(it) }.getOrNull() } ?: defaults.searchEngine,
            adBlockEnabled = bool("adBlockEnabled", defaults.adBlockEnabled),
            cosmeticFilterEnabled = bool("cosmeticFilterEnabled", defaults.cosmeticFilterEnabled),
            javaScriptEnabled = bool("javaScriptEnabled", defaults.javaScriptEnabled),
            forceDarkWebContent = bool("forceDarkWebContent", defaults.forceDarkWebContent),
            desktopModeDefault = bool("desktopModeDefault", defaults.desktopModeDefault),
            backgroundPlayEnabled = bool("backgroundPlayEnabled", defaults.backgroundPlayEnabled),
            forceContextMenuEnabled = bool("forceContextMenuEnabled", defaults.forceContextMenuEnabled),
            captureMediaEnabled = bool("captureMediaEnabled", defaults.captureMediaEnabled),
            dnsProvider = str("dnsProvider")?.let { runCatching { DnsProvider.valueOf(it) }.getOrNull() } ?: defaults.dnsProvider,
            customDnsUrl = str("customDnsUrl")?.trim() ?: defaults.customDnsUrl,
            totalAdsBlocked = defaults.totalAdsBlocked,
            allowlistedHosts = allowlist,
            speedDialSeeded = defaults.speedDialSeeded,
            audioEffectConfig = parseAudioEffectConfig(map["audioEffectConfig"] as? Map<*, *>)
        )
    }

    private fun parseAudioEffectConfig(map: Map<*, *>?): AudioEffectConfig {
        val defaults = AudioEffectConfig(enabled = true)
        if (map == null) return defaults
        val rawBands = (map["bands20Db"] as? List<*>)
            ?.mapNotNull { (it as? Number)?.toFloat() }
            ?.takeIf { it.isNotEmpty() }
            ?: defaults.bands20Db
        return AudioEffectConfig(
            enabled = (map["enabled"] as? Boolean) ?: defaults.enabled,
            bandCount = EqBandCount.fromCount((map["bandCount"] as? Number)?.toInt() ?: defaults.bandCount.count),
            presetId = (map["presetId"] as? String)?.takeIf { it.isNotBlank() } ?: defaults.presetId,
            bands20Db = AudioDspMath.normalizeBands20(rawBands),
            bassBoost = clampEffectUnit((map["bassBoost"] as? Number)?.toFloat() ?: defaults.bassBoost),
            virtualizer3D = clampEffectUnit((map["virtualizer3D"] as? Number)?.toFloat() ?: defaults.virtualizer3D),
            loudnessGain = clampEffectUnit((map["loudnessGain"] as? Number)?.toFloat() ?: defaults.loudnessGain),
            reverbRoom = (map["reverbRoom"] as? String)?.let { r ->
                runCatching { ReverbRoom.valueOf(r) }.getOrNull()
            } ?: defaults.reverbRoom,
            speakerMask = ((map["speakerMask"] as? Number)?.toInt() ?: DEFAULT_SPEAKER_MASK) and 0xFF,
            customPresets = AudioDspMath.decodeUserPresets(map["customPresetsRaw"] as? String)
        )
    }

    private fun asObjectList(raw: Any?): List<Map<*, *>> {
        val list = raw as? List<*> ?: return emptyList()
        return list.mapNotNull { it as? Map<*, *> }
    }

    private fun escapeHtmlAttr(value: String): String =
        value.replace("&", "&amp;")
            .replace("\"", "&quot;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

    private fun escapeHtmlText(value: String): String =
        value.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

    private fun unescapeHtml(value: String): String =
        value.replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")

    private fun escapeCsvCell(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        if (!needsQuotes) return value
        return "\"${value.replace("\"", "\"\"")}\""
    }
}

/**
 * Pure-Kotlin RFC-8259 JSON serializer and parser with zero Android framework
 * dependencies so unit tests and runtime share the exact same behavior.
 */
internal object SimpleJson {

    fun stringify(value: Any?, indent: Int = 2): String {
        val sb = StringBuilder()
        writeValue(sb, value, indent = indent, depth = 0)
        return sb.toString()
    }

    private fun writeValue(sb: StringBuilder, value: Any?, indent: Int, depth: Int) {
        when (value) {
            null -> sb.append("null")
            is Boolean -> sb.append(if (value) "true" else "false")
            is Int -> sb.append(value)
            is Long -> sb.append(value)
            is Float -> {
                if (value.isNaN() || value.isInfinite()) sb.append("null")
                else sb.append(value)
            }
            is Double -> {
                if (value.isNaN() || value.isInfinite()) sb.append("null")
                else sb.append(value)
            }
            is Number -> sb.append(value.toString())
            is String -> writeString(sb, value)
            is Map<*, *> -> {
                if (value.isEmpty()) {
                    sb.append("{}")
                    return
                }
                sb.append('{')
                var first = true
                value.entries.forEach { (k, v) ->
                    if (!first) sb.append(',')
                    first = false
                    if (indent > 0) {
                        sb.append('\n')
                        repeat((depth + 1) * indent) { sb.append(' ') }
                    }
                    writeString(sb, k.toString())
                    sb.append(if (indent > 0) ": " else ":")
                    writeValue(sb, v, indent, depth + 1)
                }
                if (indent > 0) {
                    sb.append('\n')
                    repeat(depth * indent) { sb.append(' ') }
                }
                sb.append('}')
            }
            is Iterable<*> -> {
                val items = value.toList()
                if (items.isEmpty()) {
                    sb.append("[]")
                    return
                }
                sb.append('[')
                items.forEachIndexed { idx, elem ->
                    if (idx > 0) sb.append(',')
                    if (indent > 0) {
                        sb.append('\n')
                        repeat((depth + 1) * indent) { sb.append(' ') }
                    }
                    writeValue(sb, elem, indent, depth + 1)
                }
                if (indent > 0) {
                    sb.append('\n')
                    repeat(depth * indent) { sb.append(' ') }
                }
                sb.append(']')
            }
            else -> writeString(sb, value.toString())
        }
    }

    private fun writeString(sb: StringBuilder, text: String) {
        sb.append('"')
        for (ch in text) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    fun parse(json: String): Any? {
        val parser = Parser(json)
        val value = parser.parseValue()
        parser.skipWhitespace()
        if (!parser.isAtEnd()) {
            error("Unexpected trailing characters in JSON at position ${parser.pos}")
        }
        return value
    }

    private class Parser(private val src: String) {
        var pos: Int = 0

        fun isAtEnd(): Boolean = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) {
                pos++
            }
        }

        fun parseValue(): Any? {
            skipWhitespace()
            if (isAtEnd()) error("Unexpected end of JSON")
            return when (val ch = src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> expectLiteral("true", true)
                'f' -> expectLiteral("false", false)
                'n' -> expectLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> error("Unexpected character '$ch' at position $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            skipWhitespace()
            val map = linkedMapOf<String, Any?>()
            if (!isAtEnd() && src[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                if (isAtEnd() || src[pos] != '"') error("Expected string key at position $pos")
                val key = parseString()
                skipWhitespace()
                if (isAtEnd() || src[pos] != ':') error("Expected ':' after key at position $pos")
                pos++
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                if (isAtEnd()) error("Unterminated JSON object")
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> error("Expected ',' or '}' at position $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            skipWhitespace()
            val list = mutableListOf<Any?>()
            if (!isAtEnd() && src[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                if (isAtEnd()) error("Unterminated JSON array")
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> error("Expected ',' or ']' at position $pos")
                }
            }
        }

        private fun parseString(): String {
            pos++ // opening '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) error("Unterminated escape sequence")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) error("Invalid unicode escape")
                                val hex = src.substring(pos, pos + 4)
                                pos += 4
                                sb.append(hex.toInt(16).toChar())
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            error("Unterminated JSON string")
        }

        private fun expectLiteral(literal: String, result: Any?): Any? {
            if (!src.startsWith(literal, pos)) {
                error("Expected '$literal' at position $pos")
            }
            pos += literal.length
            return result
        }

        private fun parseNumber(): Number {
            val start = pos
            if (src[pos] == '-') pos++
            while (pos < src.length && src[pos].isDigit()) pos++
            var isFloat = false
            if (pos < src.length && src[pos] == '.') {
                isFloat = true
                pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            val token = src.substring(start, pos)
            return if (isFloat) token.toDouble() else token.toLong()
        }
    }
}
