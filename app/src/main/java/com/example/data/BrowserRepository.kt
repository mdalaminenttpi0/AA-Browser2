package com.example.data

import com.example.data.local.BookmarkDao
import com.example.data.local.BookmarkEntity
import com.example.data.local.CosmeticRuleDao
import com.example.data.local.CosmeticRuleEntity
import com.example.data.local.CustomAdRuleDao
import com.example.data.local.CustomAdRuleEntity
import com.example.data.local.DownloadDao
import com.example.data.local.DownloadEntity
import com.example.data.local.ExtensionDao
import com.example.data.local.ExtensionEntity
import com.example.data.local.HistoryDao
import com.example.data.local.HistoryEntity
import com.example.data.local.SavedCredentialDao
import com.example.data.local.SavedCredentialEntity
import com.example.data.local.SavedPageDao
import com.example.data.local.SavedPageEntity
import com.example.data.local.ShortcutDao
import com.example.data.local.ShortcutEntity
import com.example.data.local.SiteSettingDao
import com.example.data.local.SiteSettingEntity
import com.example.data.local.TabDao
import com.example.data.local.TabEntity
import com.example.data.local.UserscriptDao
import com.example.data.local.UserscriptEntity
import kotlinx.coroutines.flow.Flow

class BrowserRepository(
    private val tabDao: TabDao,
    private val bookmarkDao: BookmarkDao,
    private val historyDao: HistoryDao,
    private val downloadDao: DownloadDao,
    private val shortcutDao: ShortcutDao,
    private val savedPageDao: SavedPageDao,
    private val userscriptDao: UserscriptDao,
    private val savedCredentialDao: SavedCredentialDao,
    private val customAdRuleDao: CustomAdRuleDao,
    private val siteSettingDao: SiteSettingDao,
    private val cosmeticRuleDao: CosmeticRuleDao,
    private val extensionDao: ExtensionDao
) {
    val bookmarksFlow: Flow<List<BookmarkEntity>> = bookmarkDao.observeAll()
    val historyFlow: Flow<List<HistoryEntity>> = historyDao.observeRecent()
    val downloadsFlow: Flow<List<DownloadEntity>> = downloadDao.observeAll()
    val shortcutsFlow: Flow<List<ShortcutEntity>> = shortcutDao.observeAll()
    val savedPagesFlow: Flow<List<SavedPageEntity>> = savedPageDao.observeAll()
    val userscriptsFlow: Flow<List<UserscriptEntity>> = userscriptDao.observeAll()
    val credentialsFlow: Flow<List<SavedCredentialEntity>> = savedCredentialDao.observeAll()
    val customAdRulesFlow: Flow<List<CustomAdRuleEntity>> = customAdRuleDao.observeAll()
    val siteSettingsFlow: Flow<List<SiteSettingEntity>> = siteSettingDao.observeAll()
    val cosmeticRulesFlow: Flow<List<CosmeticRuleEntity>> = cosmeticRuleDao.observeAll()
    val extensionsFlow: Flow<List<ExtensionEntity>> = extensionDao.observeAll()

    suspend fun loadSavedTabs(): List<TabEntity> = tabDao.getAllTabsOnce()

    suspend fun saveTabs(tabs: List<TabEntity>) {
        tabDao.clearAllTabs()
        if (tabs.isNotEmpty()) {
            tabDao.upsertTabs(tabs)
        }
    }

    suspend fun clearSavedTabs() {
        tabDao.clearAllTabs()
    }

    suspend fun addBookmark(url: String, title: String) {
        bookmarkDao.insert(BookmarkEntity(url = url, title = title.ifBlank { url }))
    }

    suspend fun addBookmarks(items: List<Pair<String, String>>) {
        val entities = items.map { (url, title) ->
            BookmarkEntity(url = url, title = title.ifBlank { url })
        }
        bookmarkDao.insertAll(entities)
    }

    suspend fun removeBookmarkByUrl(url: String) = bookmarkDao.deleteByUrl(url)
    suspend fun removeBookmarkById(id: Long) = bookmarkDao.deleteById(id)

    suspend fun recordHistory(url: String, title: String) {
        if (url.isBlank() || url.startsWith("aa://") || url.startsWith("file://")) return
        historyDao.insert(HistoryEntity(url = url, title = title.ifBlank { url }))
    }

    suspend fun deleteHistoryItem(id: Long) = historyDao.deleteById(id)
    suspend fun clearHistory() = historyDao.clearAll()

    suspend fun insertDownload(entity: DownloadEntity): Long = downloadDao.insert(entity)
    suspend fun getActiveDownloadsOnce(): List<DownloadEntity> = downloadDao.getActiveDownloadsOnce()
    suspend fun updateDownloadProgress(
        id: Long,
        downloadedBytes: Long,
        totalBytes: Long,
        status: String,
        localUri: String?
    ) = downloadDao.updateProgress(id, downloadedBytes, totalBytes, status, localUri)

    suspend fun getDownloadByIdOnce(id: Long): DownloadEntity? = downloadDao.getByIdOnce(id)
    suspend fun updateDownloadFileNameAndUri(id: Long, fileName: String, localUri: String?) =
        downloadDao.updateFileNameAndUri(id, fileName, localUri)
    suspend fun pauseInterruptedInAppDownloads() = downloadDao.pauseInterruptedInAppDownloads()

    suspend fun deleteDownload(id: Long) = downloadDao.deleteById(id)
    suspend fun clearCompletedDownloads() = downloadDao.clearCompleted()

    suspend fun addShortcut(
        title: String,
        url: String,
        parentFolderId: Long? = null,
        colorArgb: Long = 0L
    ) {
        val nextOrder = (shortcutDao.getAllOnce().maxOfOrNull { it.sortOrder } ?: -1) + 1
        shortcutDao.insert(
            ShortcutEntity(
                title = title.ifBlank { url },
                url = url,
                isFolder = false,
                parentFolderId = parentFolderId,
                colorArgb = colorArgb,
                sortOrder = nextOrder
            )
        )
    }

    suspend fun createSpeedDialFolder(title: String, colorArgb: Long = 0L): Long {
        val nextOrder = (shortcutDao.getAllOnce().maxOfOrNull { it.sortOrder } ?: -1) + 1
        return shortcutDao.insert(
            ShortcutEntity(
                title = title.ifBlank { "Folder" },
                url = "",
                isFolder = true,
                parentFolderId = null,
                colorArgb = colorArgb,
                sortOrder = nextOrder
            )
        )
    }

    suspend fun updateShortcut(entity: ShortcutEntity) {
        shortcutDao.update(entity)
    }

    suspend fun deleteShortcut(id: Long) = shortcutDao.deleteByIdOrChildren(id)

    suspend fun moveShortcutOrder(itemId: Long, delta: Int) {
        val all = shortcutDao.getAllOnce()
        val target = all.firstOrNull { it.id == itemId } ?: return
        val siblings = all.filter { it.parentFolderId == target.parentFolderId }.toMutableList()
        val idx = siblings.indexOfFirst { it.id == itemId }
        val newIdx = (idx + delta).coerceIn(0, siblings.lastIndex)
        if (idx == -1 || idx == newIdx) return
        val moved = siblings.removeAt(idx)
        siblings.add(newIdx, moved)
        val updated = siblings.mapIndexed { order, item -> item.copy(sortOrder = order) }
        shortcutDao.updateAll(updated)
    }

    suspend fun reorderShortcuts(parentFolderId: Long?, orderedIds: List<Long>) {
        if (orderedIds.isEmpty()) return
        val all = shortcutDao.getAllOnce()
        val siblingsById = all.filter { it.parentFolderId == parentFolderId }.associateBy { it.id }
        if (siblingsById.isEmpty()) return
        val orderedSet = orderedIds.toHashSet()
        val reordered = buildList {
            orderedIds.forEach { id ->
                siblingsById[id]?.let { add(it) }
            }
            siblingsById.values.filterNot { orderedSet.contains(it.id) }.forEach { add(it) }
        }.mapIndexed { index, entity -> entity.copy(sortOrder = index) }
        shortcutDao.updateAll(reordered)
    }

    suspend fun seedDefaultSpeedDialsIfEmpty() {
        if (shortcutDao.countOnce() > 0) return
        insertDefaultSpeedDials()
    }

    suspend fun resetDefaultSpeedDials() {
        shortcutDao.clearAll()
        insertDefaultSpeedDials()
    }

    private suspend fun insertDefaultSpeedDials() {
        var order = 0
        com.example.browser.DEFAULT_SPEED_DIAL_FOLDERS.forEach { folderSeed ->
            val folderId = shortcutDao.insert(
                ShortcutEntity(
                    title = folderSeed.title,
                    url = "",
                    isFolder = true,
                    parentFolderId = null,
                    sortOrder = order++
                )
            )
            folderSeed.items.forEachIndexed { childIdx, item ->
                shortcutDao.insert(
                    ShortcutEntity(
                        title = item.title,
                        url = item.url,
                        isFolder = false,
                        parentFolderId = folderId,
                        colorArgb = item.colorArgb,
                        sortOrder = childIdx
                    )
                )
            }
        }
        com.example.browser.DEFAULT_SPEED_DIALS.forEach { item ->
            shortcutDao.insert(
                ShortcutEntity(
                    title = item.title,
                    url = item.url,
                    isFolder = false,
                    parentFolderId = null,
                    colorArgb = item.colorArgb,
                    sortOrder = order++
                )
            )
        }
    }

    suspend fun addSavedPage(page: SavedPageEntity) = savedPageDao.insert(page)
    suspend fun deleteSavedPage(id: Long) = savedPageDao.deleteById(id)

    suspend fun saveUserscript(script: UserscriptEntity) {
        if (script.id == 0L) userscriptDao.insert(script) else userscriptDao.update(script)
    }

    suspend fun deleteUserscript(id: Long) = userscriptDao.deleteById(id)

    suspend fun saveCredential(credential: SavedCredentialEntity) {
        if (credential.id == 0L) savedCredentialDao.insert(credential)
        else savedCredentialDao.update(credential)
    }

    suspend fun deleteCredential(id: Long) = savedCredentialDao.deleteById(id)

    suspend fun addCustomAdRule(pattern: String, isWhitelist: Boolean) {
        customAdRuleDao.insert(
            CustomAdRuleEntity(pattern = pattern.trim().lowercase(), isWhitelist = isWhitelist)
        )
    }

    suspend fun deleteCustomAdRule(id: Long) = customAdRuleDao.deleteById(id)

    suspend fun upsertSiteSetting(setting: SiteSettingEntity) = siteSettingDao.upsert(setting)
    suspend fun deleteSiteSetting(host: String) = siteSettingDao.deleteByHost(host)

    suspend fun addCosmeticRule(host: String, selector: String) {
        cosmeticRuleDao.insert(CosmeticRuleEntity(host = host, cssSelector = selector))
    }

    suspend fun deleteCosmeticRule(id: Long) = cosmeticRuleDao.deleteById(id)
    suspend fun deleteCosmeticRulesForHost(host: String) = cosmeticRuleDao.deleteByHost(host)

    suspend fun upsertExtension(extension: ExtensionEntity) = extensionDao.upsert(extension)
    suspend fun setExtensionEnabled(id: String, enabled: Boolean) = extensionDao.setEnabled(id, enabled)
    suspend fun deleteExtension(id: String) = extensionDao.deleteById(id)

    suspend fun getBookmarksOnce(): List<BookmarkEntity> = bookmarkDao.getAllOnce()
    suspend fun getShortcutsOnce(): List<ShortcutEntity> = shortcutDao.getAllOnce()
    suspend fun getCredentialsOnce(): List<SavedCredentialEntity> = savedCredentialDao.getAllOnce()
    suspend fun getHistoryOnce(): List<HistoryEntity> = historyDao.getAllOnce()
    suspend fun getUserscriptsOnce(): List<UserscriptEntity> = userscriptDao.getAllOnce()
    suspend fun getCustomAdRulesOnce(): List<CustomAdRuleEntity> = customAdRuleDao.getAllOnce()
    suspend fun getSiteSettingsOnce(): List<SiteSettingEntity> = siteSettingDao.getAllOnce()
    suspend fun getCosmeticRulesOnce(): List<CosmeticRuleEntity> = cosmeticRuleDao.getAllOnce()

    suspend fun importBookmarks(items: List<BookmarkEntity>, replace: Boolean): Int {
        if (replace) bookmarkDao.clearAll()
        val existingUrls = if (replace) emptySet() else bookmarkDao.getAllOnce().map { it.url.trim() }.toHashSet()
        val seenImportUrls = HashSet<String>()
        val toInsert = items.mapNotNull { item ->
            val url = item.url.trim()
            if (url.isBlank()) return@mapNotNull null
            if (!replace && existingUrls.contains(url)) return@mapNotNull null
            if (!seenImportUrls.add(url)) return@mapNotNull null
            BookmarkEntity(
                id = 0L,
                url = url,
                title = item.title.ifBlank { url },
                createdAt = item.createdAt
            )
        }
        if (toInsert.isNotEmpty()) {
            bookmarkDao.insertAll(toInsert)
        }
        return toInsert.size
    }

    suspend fun importSpeedDialShortcuts(items: List<ShortcutEntity>, replace: Boolean): Int {
        if (replace) shortcutDao.clearAll()
        val existing = if (replace) emptyList() else shortcutDao.getAllOnce()
        val nextSortOrderBase = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1

        val folderMap = mutableMapOf<Long, Long>()
        val existingFoldersByTitle = existing
            .filter { it.isFolder }
            .associateBy { it.title.trim().lowercase() }

        val existingChildrenKeys = existing
            .filterNot { it.isFolder }
            .map { Triple(it.parentFolderId, it.title.trim().lowercase(), it.url.trim()) }
            .toHashSet()

        var insertedCount = 0
        val folders = items.filter { it.isFolder }.sortedBy { it.sortOrder }
        folders.forEachIndexed { idx, folder ->
            val normalizedTitle = folder.title.trim().ifBlank { "Folder" }
            val existingMatch = if (replace) null else existingFoldersByTitle[normalizedTitle.lowercase()]
            val targetId = if (existingMatch != null) {
                existingMatch.id
            } else {
                insertedCount++
                shortcutDao.insert(
                    ShortcutEntity(
                        id = 0L,
                        title = normalizedTitle,
                        url = "",
                        isFolder = true,
                        parentFolderId = null,
                        colorArgb = folder.colorArgb,
                        sortOrder = if (replace) folder.sortOrder else nextSortOrderBase + idx,
                        createdAt = folder.createdAt
                    )
                )
            }
            if (folder.id > 0L) {
                folderMap[folder.id] = targetId
            }
        }

        val tiles = items.filterNot { it.isFolder }.sortedBy { it.sortOrder }
        tiles.forEachIndexed { idx, tile ->
            val cleanUrl = tile.url.trim()
            if (cleanUrl.isBlank()) return@forEachIndexed
            val cleanTitle = tile.title.trim().ifBlank { cleanUrl }
            val resolvedParentId = tile.parentFolderId?.let { oldPid -> folderMap[oldPid] }
            val key = Triple(resolvedParentId, cleanTitle.lowercase(), cleanUrl)
            if (!replace && !existingChildrenKeys.add(key)) return@forEachIndexed

            shortcutDao.insert(
                ShortcutEntity(
                    id = 0L,
                    title = cleanTitle,
                    url = cleanUrl,
                    isFolder = false,
                    parentFolderId = resolvedParentId,
                    colorArgb = tile.colorArgb,
                    sortOrder = if (replace) tile.sortOrder else nextSortOrderBase + folders.size + idx,
                    createdAt = tile.createdAt
                )
            )
            insertedCount++
        }
        return insertedCount
    }

    suspend fun importCredentials(items: List<SavedCredentialEntity>, replace: Boolean): Int {
        if (replace) savedCredentialDao.clearAll()
        val existingByKey = if (replace) {
            emptyMap()
        } else {
            savedCredentialDao.getAllOnce().associateBy {
                it.host.trim().lowercase().removePrefix("www.") to it.username.trim()
            }
        }
        var count = 0
        val toInsert = mutableListOf<SavedCredentialEntity>()
        val seenKeys = HashSet<Pair<String, String>>()

        items.forEach { item ->
            val cleanHost = item.host.trim().lowercase().removePrefix("www.")
            val cleanUser = item.username.trim()
            if (item.password.isBlank() || (cleanHost.isBlank() && item.url.isBlank())) return@forEach
            val key = cleanHost to cleanUser
            if (!seenKeys.add(key)) return@forEach

            val existing = existingByKey[key]
            if (existing != null) {
                if (existing.password != item.password && item.updatedAt >= existing.updatedAt) {
                    savedCredentialDao.update(
                        existing.copy(
                            url = item.url.ifBlank { existing.url },
                            password = item.password,
                            updatedAt = item.updatedAt
                        )
                    )
                    count++
                }
            } else {
                toInsert.add(
                    SavedCredentialEntity(
                        id = 0L,
                        host = cleanHost.ifBlank { item.host },
                        url = item.url,
                        username = cleanUser,
                        password = item.password,
                        updatedAt = item.updatedAt
                    )
                )
                count++
            }
        }
        if (toInsert.isNotEmpty()) {
            savedCredentialDao.insertAll(toInsert)
        }
        return count
    }

    suspend fun importHistory(items: List<HistoryEntity>, replace: Boolean): Int {
        if (replace) historyDao.clearAll()
        val existingUrls = if (replace) emptySet() else historyDao.getAllOnce().map { it.url.trim() }.toHashSet()
        val seen = HashSet<String>()
        val toInsert = items.mapNotNull { item ->
            val url = item.url.trim()
            if (url.isBlank() || url.startsWith("aa://") || url.startsWith("file://")) return@mapNotNull null
            if (!replace && existingUrls.contains(url)) return@mapNotNull null
            if (!seen.add(url)) return@mapNotNull null
            HistoryEntity(
                id = 0L,
                url = url,
                title = item.title.ifBlank { url },
                visitedAt = item.visitedAt
            )
        }
        if (toInsert.isNotEmpty()) {
            historyDao.insertAll(toInsert)
        }
        return toInsert.size
    }

    suspend fun importUserscripts(items: List<UserscriptEntity>, replace: Boolean): Int {
        if (replace) userscriptDao.clearAll()
        val existingKeys = if (replace) {
            HashSet()
        } else {
            userscriptDao.getAllOnce().mapTo(HashSet()) { it.name.trim() to it.urlPattern.trim() }
        }
        val toInsert = items.mapNotNull { item ->
            val name = item.name.trim()
            val pattern = item.urlPattern.trim().ifBlank { "*" }
            if (name.isBlank() || item.scriptCode.isBlank()) return@mapNotNull null
            if (!existingKeys.add(name to pattern)) return@mapNotNull null
            UserscriptEntity(
                id = 0L,
                name = name,
                urlPattern = pattern,
                scriptCode = item.scriptCode,
                enabled = item.enabled,
                createdAt = item.createdAt
            )
        }
        if (toInsert.isNotEmpty()) {
            userscriptDao.insertAll(toInsert)
        }
        return toInsert.size
    }

    suspend fun importCustomAdRules(items: List<CustomAdRuleEntity>, replace: Boolean): Int {
        if (replace) customAdRuleDao.clearAll()
        val existingKeys = if (replace) {
            HashSet()
        } else {
            customAdRuleDao.getAllOnce().mapTo(HashSet()) { it.pattern.trim().lowercase() to it.isWhitelist }
        }
        val toInsert = items.mapNotNull { item ->
            val pattern = item.pattern.trim().lowercase()
            if (pattern.isBlank()) return@mapNotNull null
            if (!existingKeys.add(pattern to item.isWhitelist)) return@mapNotNull null
            CustomAdRuleEntity(
                id = 0L,
                pattern = pattern,
                isWhitelist = item.isWhitelist,
                createdAt = item.createdAt
            )
        }
        if (toInsert.isNotEmpty()) {
            customAdRuleDao.insertAll(toInsert)
        }
        return toInsert.size
    }

    suspend fun importSiteSettings(items: List<SiteSettingEntity>, replace: Boolean): Int {
        if (replace) siteSettingDao.clearAll()
        val sanitized = items.mapNotNull { item ->
            val host = item.host.trim().lowercase().removePrefix("www.")
            if (host.isBlank()) return@mapNotNull null
            item.copy(host = host)
        }.distinctBy { it.host }
        if (sanitized.isNotEmpty()) {
            siteSettingDao.upsertAll(sanitized)
        }
        return sanitized.size
    }

    suspend fun importCosmeticRules(items: List<CosmeticRuleEntity>, replace: Boolean): Int {
        if (replace) cosmeticRuleDao.clearAll()
        val existingKeys = if (replace) {
            HashSet()
        } else {
            cosmeticRuleDao.getAllOnce().mapTo(HashSet()) {
                it.host.trim().lowercase().removePrefix("www.") to it.cssSelector.trim()
            }
        }
        val toInsert = items.mapNotNull { item ->
            val host = item.host.trim().lowercase().removePrefix("www.")
            val selector = item.cssSelector.trim()
            if (host.isBlank() || selector.isBlank()) return@mapNotNull null
            if (!existingKeys.add(host to selector)) return@mapNotNull null
            CosmeticRuleEntity(
                id = 0L,
                host = host,
                cssSelector = selector,
                createdAt = item.createdAt
            )
        }
        if (toInsert.isNotEmpty()) {
            cosmeticRuleDao.insertAll(toInsert)
        }
        return toInsert.size
    }
}
