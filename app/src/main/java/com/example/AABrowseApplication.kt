package com.example

import android.app.Application
import com.example.adblock.AdBlockEngine
import com.example.audio.SystemAudioEffectManager
import com.example.data.BrowserRepository
import com.example.data.local.BrowserDatabase
import com.example.data.prefs.BrowserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class AABrowseApplication : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val database: BrowserDatabase by lazy { BrowserDatabase.getInstance(this) }

    val preferencesRepository: BrowserPreferencesRepository by lazy {
        BrowserPreferencesRepository(this)
    }

    val browserRepository: BrowserRepository by lazy {
        BrowserRepository(
            tabDao = database.tabDao(),
            bookmarkDao = database.bookmarkDao(),
            historyDao = database.historyDao(),
            downloadDao = database.downloadDao(),
            shortcutDao = database.shortcutDao(),
            savedPageDao = database.savedPageDao(),
            userscriptDao = database.userscriptDao(),
            savedCredentialDao = database.savedCredentialDao(),
            customAdRuleDao = database.customAdRuleDao(),
            siteSettingDao = database.siteSettingDao(),
            cosmeticRuleDao = database.cosmeticRuleDao(),
            extensionDao = database.extensionDao()
        )
    }

    val adBlockEngine: AdBlockEngine by lazy { AdBlockEngine() }

    val audioEffectManager: SystemAudioEffectManager by lazy { SystemAudioEffectManager(this) }

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            preferencesRepository.settingsFlow
                .map { it.audioEffectConfig }
                .distinctUntilChanged()
                .collect { cfg ->
                    audioEffectManager.applyConfig(cfg)
                }
        }
    }

    fun persistAudioEffectConfigAsync(config: com.example.audio.AudioEffectConfig) {
        audioEffectManager.applyConfig(config)
        appScope.launch {
            preferencesRepository.updateAudioEffectConfig { config }
        }
    }
}
