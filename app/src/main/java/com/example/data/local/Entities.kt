package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "tabs")
data class TabEntity(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val sortOrder: Int,
    val isDesktopMode: Boolean = true,
    val lastAccessedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val url: String,
    val title: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val url: String,
    val title: String,
    val visitedAt: Long = System.currentTimeMillis()
)

enum class DownloadStatus {
    PENDING,
    RUNNING,
    PAUSED,
    SUCCESSFUL,
    FAILED
}

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val systemDownloadId: Long,
    val url: String,
    val fileName: String,
    val mimeType: String,
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val status: String = DownloadStatus.PENDING.name,
    val localUri: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "shortcuts")
data class ShortcutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val isFolder: Boolean = false,
    val parentFolderId: Long? = null,
    val colorArgb: Long = 0L,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "saved_pages")
data class SavedPageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val filePath: String,
    val fileSizeBytes: Long = 0L,
    val savedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "userscripts")
data class UserscriptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val urlPattern: String,
    val scriptCode: String,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "saved_credentials")
data class SavedCredentialEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val host: String,
    val url: String,
    val username: String,
    val password: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "custom_ad_rules")
data class CustomAdRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val pattern: String,
    val isWhitelist: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "site_settings")
data class SiteSettingEntity(
    @PrimaryKey val host: String,
    val allowAds: Boolean = false,
    val jsEnabled: Boolean? = null,
    val desktopMode: Boolean? = null,
    val forceContextMenu: Boolean? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "cosmetic_rules")
data class CosmeticRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val host: String,
    val cssSelector: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "extensions")
data class ExtensionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val version: String,
    val description: String = "",
    val installDir: String,
    val iconPath: String? = null,
    val popupPath: String? = null,
    val optionsPath: String? = null,
    val contentScriptsJson: String = "[]",
    val dnrRulesCount: Int = 0,
    val enabled: Boolean = true,
    val sourceUrl: String = "",
    val installedAt: Long = System.currentTimeMillis()
)
