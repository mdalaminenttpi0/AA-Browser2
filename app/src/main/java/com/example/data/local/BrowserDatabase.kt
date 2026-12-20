package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TabEntity::class,
        BookmarkEntity::class,
        HistoryEntity::class,
        DownloadEntity::class,
        ShortcutEntity::class,
        SavedPageEntity::class,
        UserscriptEntity::class,
        SavedCredentialEntity::class,
        CustomAdRuleEntity::class,
        SiteSettingEntity::class,
        CosmeticRuleEntity::class,
        ExtensionEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class BrowserDatabase : RoomDatabase() {
    abstract fun tabDao(): TabDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun historyDao(): HistoryDao
    abstract fun downloadDao(): DownloadDao
    abstract fun shortcutDao(): ShortcutDao
    abstract fun savedPageDao(): SavedPageDao
    abstract fun userscriptDao(): UserscriptDao
    abstract fun savedCredentialDao(): SavedCredentialDao
    abstract fun customAdRuleDao(): CustomAdRuleDao
    abstract fun siteSettingDao(): SiteSettingDao
    abstract fun cosmeticRuleDao(): CosmeticRuleDao
    abstract fun extensionDao(): ExtensionDao

    companion object {
        @Volatile
        private var INSTANCE: BrowserDatabase? = null

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE shortcuts ADD COLUMN isFolder INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE shortcuts ADD COLUMN parentFolderId INTEGER")
                db.execSQL("ALTER TABLE shortcuts ADD COLUMN colorArgb INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE shortcuts ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context): BrowserDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    BrowserDatabase::class.java,
                    "aa_browse_db"
                )
                    .addMigrations(MIGRATION_3_4)
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
