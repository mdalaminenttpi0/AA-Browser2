package com.example.browser

import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import com.example.AABrowseApplication
import com.example.audio.AudioDspMath
import com.example.audio.AudioEffectConfig
import com.example.audio.BUILT_IN_EQ_PRESETS
import com.example.audio.EqBandCount
import com.example.audio.EqPreset
import com.example.audio.ReverbRoom
import com.example.audio.SurroundSpeaker
import com.example.audio.clampEffectUnit
import com.example.data.BrowserRepository
import com.example.data.local.SiteSettingEntity
import com.example.data.prefs.AnimationStyle
import com.example.data.prefs.BrowserIconEffect
import com.example.data.prefs.BrowserPreferencesRepository
import com.example.data.prefs.BrowserSettings
import com.example.data.prefs.CornerStyle
import com.example.data.prefs.DnsProvider
import com.example.data.prefs.SearchEngine
import com.example.data.prefs.TextStyleOption
import com.example.data.prefs.ThemeAccent
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.WallpaperStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

internal class BrowserAudioAndSettingsController(
    private val app: AABrowseApplication,
    private val scope: CoroutineScope,
    private val repository: BrowserRepository,
    private val prefsRepo: BrowserPreferencesRepository,
    private val tabController: BrowserTabController,
    private val settings: StateFlow<BrowserSettings>,
    private val siteSettings: StateFlow<List<SiteSettingEntity>>,
    private val tabs: MutableStateFlow<List<BrowserTab>>,
    private val activeTabId: StateFlow<String>,
    private val liveEqOverlay: MutableStateFlow<AudioEffectConfig?>,
    private val snackbarMessages: MutableSharedFlow<String>,
    private val webViewCommands: MutableSharedFlow<WebViewCommand>
) {
    private var eqPersistJob: Job? = null
    private var eqWebDispatchJob: Job? = null

    fun cancelEqPersistOnClear() {
        eqPersistJob?.cancel()
        eqPersistJob = null
        eqWebDispatchJob?.cancel()
        eqWebDispatchJob = null
        liveEqOverlay.value?.let { pending ->
            app.persistAudioEffectConfigAsync(pending)
            liveEqOverlay.value = null
        }
    }

    fun clearPendingEqOverlay() {
        eqPersistJob?.cancel()
        eqPersistJob = null
        eqWebDispatchJob?.cancel()
        eqWebDispatchJob = null
        liveEqOverlay.value = null
    }

    fun setThemeMode(mode: ThemeMode) = scope.launch { prefsRepo.setThemeMode(mode) }
    fun setOledBlackMode(enabled: Boolean) = scope.launch { prefsRepo.setOledBlackMode(enabled) }
    fun setThemeAccent(accent: ThemeAccent) = scope.launch { prefsRepo.setThemeAccent(accent) }
    fun setCustomAccentArgb(argb: Long) = scope.launch { prefsRepo.setCustomAccentArgb(argb) }
    fun setWallpaperStyle(style: WallpaperStyle) = scope.launch { prefsRepo.setWallpaperStyle(style) }
    fun setWallpaperDim(dim: Float) = scope.launch { prefsRepo.setWallpaperDim(dim) }
    fun setWallpaperBlur(blur: Float) = scope.launch { prefsRepo.setWallpaperBlur(blur) }
    fun setAnimatedWallpaper(enabled: Boolean) = scope.launch { prefsRepo.setAnimatedWallpaper(enabled) }
    fun setAnimationStyle(style: AnimationStyle) = scope.launch { prefsRepo.setAnimationStyle(style) }

    fun setIconEffect(effect: BrowserIconEffect) = scope.launch {
        prefsRepo.setIconEffect(effect)
        AppIconManager.applyLauncherAppIcon(app, effect)
        snackbarMessages.tryEmit("App icon updated to ${effect.label}")
    }

    fun setUiTextScale(scale: Float) = scope.launch { prefsRepo.setUiTextScale(scale) }
    fun setWebTextZoom(zoom: Int) = scope.launch { prefsRepo.setWebTextZoom(zoom) }
    fun setTextStyleOption(option: TextStyleOption) = scope.launch { prefsRepo.setTextStyleOption(option) }
    fun setCornerStyle(style: CornerStyle) = scope.launch { prefsRepo.setCornerStyle(style) }
    fun setSurfaceOpacity(opacity: Float) = scope.launch { prefsRepo.setSurfaceOpacity(opacity) }
    fun setBottomAddressBar(enabled: Boolean) = scope.launch { prefsRepo.setBottomAddressBar(enabled) }
    fun setSingleLineToolbar(enabled: Boolean) = scope.launch { prefsRepo.setSingleLineToolbar(enabled) }
    fun setShowNavBack(enabled: Boolean) = scope.launch { prefsRepo.setShowNavBack(enabled) }
    fun setShowNavForward(enabled: Boolean) = scope.launch { prefsRepo.setShowNavForward(enabled) }
    fun setShowNavHome(enabled: Boolean) = scope.launch { prefsRepo.setShowNavHome(enabled) }
    fun setShowNavDownload(enabled: Boolean) = scope.launch { prefsRepo.setShowNavDownload(enabled) }

    fun setCustomWallpaperFromUri(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val wallDir = File(app.filesDir, "wallpapers").apply { mkdirs() }
                wallDir.listFiles()?.forEach { runCatching { it.delete() } }
                val dest = File(wallDir, "custom_wallpaper_${System.currentTimeMillis()}.jpg")
                app.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                } ?: error("Unable to open selected image")
                prefsRepo.setCustomWallpaperPath(dest.absolutePath)
                snackbarMessages.tryEmit("Custom wallpaper applied")
            }.onFailure { err ->
                snackbarMessages.tryEmit("Failed to load wallpaper: ${err.localizedMessage ?: "Error"}")
            }
        }
    }

    fun applyThemePreset(
        themeMode: ThemeMode,
        oledBlackMode: Boolean,
        themeAccent: ThemeAccent,
        wallpaperStyle: WallpaperStyle,
        animatedWallpaper: Boolean,
        animationStyle: AnimationStyle,
        textStyleOption: TextStyleOption,
        cornerStyle: CornerStyle
    ) = scope.launch {
        prefsRepo.applyThemePreset(
            themeMode = themeMode,
            oledBlackMode = oledBlackMode,
            themeAccent = themeAccent,
            wallpaperStyle = wallpaperStyle,
            animatedWallpaper = animatedWallpaper,
            animationStyle = animationStyle,
            textStyleOption = textStyleOption,
            cornerStyle = cornerStyle
        )
        snackbarMessages.tryEmit("Theme preset applied")
    }

    fun resetThemeToDefaults() = scope.launch {
        prefsRepo.resetThemeToDefaults()
        AppIconManager.applyLauncherAppIcon(app, BrowserIconEffect.NORMAL)
        snackbarMessages.tryEmit("Theme reset to defaults")
    }

    // Equalizer & 3D Surround Speakers
    fun refreshAudioEffects() {
        val active = liveEqOverlay.value ?: settings.value.audioEffectConfig
        app.audioEffectManager.applyConfig(active)
        app.audioEffectManager.refreshActivePlayback()
        webViewCommands.tryEmit(WebViewCommand.ApplyAudioDsp(active))
    }

    private fun currentAudioConfig(): AudioEffectConfig =
        liveEqOverlay.value ?: settings.value.audioEffectConfig

    private fun updateAudioConfigLiveDebounced(transform: (AudioEffectConfig) -> AudioEffectConfig) {
        val next = transform(currentAudioConfig())
        liveEqOverlay.value = next
        app.audioEffectManager.applyConfig(next)
        eqWebDispatchJob?.cancel()
        eqWebDispatchJob = scope.launch {
            delay(35L)
            webViewCommands.tryEmit(WebViewCommand.ApplyAudioDsp(next))
        }
        eqPersistJob?.cancel()
        eqPersistJob = scope.launch {
            delay(160L)
            prefsRepo.updateAudioEffectConfig { next }
            liveEqOverlay.update { cur -> if (cur == next) null else cur }
        }
    }

    private fun updateAudioConfigImmediate(transform: (AudioEffectConfig) -> AudioEffectConfig) {
        eqPersistJob?.cancel()
        eqPersistJob = null
        eqWebDispatchJob?.cancel()
        eqWebDispatchJob = null
        val next = transform(currentAudioConfig())
        liveEqOverlay.value = next
        app.audioEffectManager.applyConfig(next)
        webViewCommands.tryEmit(WebViewCommand.ApplyAudioDsp(next))
        scope.launch {
            prefsRepo.updateAudioEffectConfig { next }
            liveEqOverlay.update { cur -> if (cur == next) null else cur }
        }
    }

    fun setEqEnabled(enabled: Boolean) {
        updateAudioConfigImmediate { it.copy(enabled = enabled) }
    }

    fun setEqBandCount(bandCount: EqBandCount) {
        updateAudioConfigImmediate { it.copy(bandCount = bandCount) }
    }

    fun updateEqBandGain(bandIndex: Int, gainDb: Float) {
        updateAudioConfigLiveDebounced { cfg ->
            val updated20 = AudioDspMath.applyBandEditTo20Curve(
                current20Db = cfg.bands20Db,
                mode = cfg.bandCount,
                bandIndex = bandIndex,
                newDb = gainDb
            )
            cfg.copy(presetId = "custom", bands20Db = updated20)
        }
    }

    fun selectEqPreset(preset: EqPreset) {
        updateAudioConfigImmediate { cfg ->
            cfg.copy(
                enabled = true,
                presetId = preset.id,
                bands20Db = AudioDspMath.normalizeBands20(preset.bands20Db),
                bassBoost = clampEffectUnit(preset.bassBoost),
                virtualizer3D = clampEffectUnit(preset.virtualizer3D),
                loudnessGain = clampEffectUnit(preset.loudnessGain),
                reverbRoom = preset.reverbRoom,
                speakerMask = preset.speakerMask and 0xFF
            )
        }
    }

    fun saveCustomEqPreset(name: String) {
        val cleanName = name.trim().ifBlank { "Custom Studio" }.take(36)
        val newId = "user_${System.currentTimeMillis()}"
        updateAudioConfigImmediate { cfg ->
            val newPreset = EqPreset(
                id = newId,
                name = cleanName,
                category = "Saved",
                bands20Db = AudioDspMath.normalizeBands20(cfg.bands20Db),
                bassBoost = cfg.bassBoost,
                virtualizer3D = cfg.virtualizer3D,
                loudnessGain = cfg.loudnessGain,
                reverbRoom = cfg.reverbRoom,
                speakerMask = cfg.speakerMask,
                isUserSaved = true
            )
            val withoutSameName = cfg.customPresets.filterNot {
                it.name.equals(cleanName, ignoreCase = true)
            }
            cfg.copy(
                presetId = newId,
                customPresets = (listOf(newPreset) + withoutSameName).take(20)
            )
        }
        snackbarMessages.tryEmit("Saved preset \"$cleanName\"")
    }

    fun deleteCustomEqPreset(presetId: String) {
        updateAudioConfigImmediate { cfg ->
            val nextCustom = cfg.customPresets.filterNot { it.id == presetId }
            val nextPresetId = if (cfg.presetId == presetId) "custom" else cfg.presetId
            cfg.copy(customPresets = nextCustom, presetId = nextPresetId)
        }
    }

    fun toggleSurroundSpeaker(speaker: SurroundSpeaker) {
        updateAudioConfigImmediate { cfg ->
            cfg.copy(speakerMask = AudioDspMath.toggleSpeakerMask(cfg.speakerMask, speaker))
        }
    }

    fun setSurroundSpeakerMask(mask: Int) {
        updateAudioConfigImmediate { cfg ->
            cfg.copy(speakerMask = mask and 0xFF)
        }
    }

    fun setEqBassBoost(value: Float) {
        updateAudioConfigLiveDebounced { cfg ->
            cfg.copy(bassBoost = clampEffectUnit(value))
        }
    }

    fun setEqVirtualizer3D(value: Float) {
        updateAudioConfigLiveDebounced { cfg ->
            cfg.copy(virtualizer3D = clampEffectUnit(value))
        }
    }

    fun setEqLoudnessGain(value: Float) {
        updateAudioConfigLiveDebounced { cfg ->
            cfg.copy(loudnessGain = clampEffectUnit(value))
        }
    }

    fun setEqReverbRoom(room: ReverbRoom) {
        updateAudioConfigImmediate { cfg ->
            cfg.copy(reverbRoom = room)
        }
    }

    fun resetEqAnd3D() {
        val flat = BUILT_IN_EQ_PRESETS.first { it.id == "flat" }
        updateAudioConfigImmediate { cfg ->
            AudioEffectConfig(
                enabled = true,
                bandCount = cfg.bandCount,
                presetId = flat.id,
                bands20Db = flat.bands20Db,
                bassBoost = 0f,
                virtualizer3D = 0.35f,
                loudnessGain = 0f,
                reverbRoom = ReverbRoom.NONE,
                speakerMask = 0xFF,
                customPresets = cfg.customPresets
            )
        }
        snackbarMessages.tryEmit("Equalizer & 3D Surround reset")
    }

    fun setSearchEngine(engine: SearchEngine) = scope.launch { prefsRepo.setSearchEngine(engine) }

    fun setAdBlockEnabled(enabled: Boolean) = scope.launch {
        prefsRepo.setAdBlockEnabled(enabled)
        val tab = tabController.currentTab()
        if (!tab.isHome) webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
    }

    fun setCosmeticFilterEnabled(enabled: Boolean) = scope.launch {
        prefsRepo.setCosmeticFilterEnabled(enabled)
        val tab = tabController.currentTab()
        if (!tab.isHome) webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
    }

    fun setJavaScriptEnabled(enabled: Boolean) = scope.launch {
        prefsRepo.setJavaScriptEnabled(enabled)
        val tab = tabController.currentTab()
        if (!tab.isHome) {
            val cleanHost = tab.displayHost.lowercase().removePrefix("www.")
            val existingOverride = siteSettings.value.firstOrNull { it.host.equals(cleanHost, ignoreCase = true) }
            if (existingOverride?.jsEnabled != null) {
                launch(Dispatchers.IO) {
                    repository.upsertSiteSetting(
                        existingOverride.copy(jsEnabled = enabled, updatedAt = System.currentTimeMillis())
                    )
                }
            }
            webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
        }
    }

    fun setForceDarkWebContent(enabled: Boolean) = scope.launch { prefsRepo.setForceDarkWebContent(enabled) }

    fun setDesktopModeDefault(enabled: Boolean) = scope.launch {
        prefsRepo.setDesktopModeDefault(enabled)
        val activeId = activeTabId.value
        val overrides = siteSettings.value
        var reloadCmd: WebViewCommand.ApplyDesktopModeAndReload? = null
        tabs.update { list ->
            list.map { tab ->
                val cleanHost = tab.displayHost.lowercase().removePrefix("www.")
                val hasSiteOverride = !tab.isHome && overrides.any {
                    it.host.equals(cleanHost, ignoreCase = true) && it.desktopMode != null
                }
                if (hasSiteOverride) {
                    tab
                } else {
                    val nextUrl = if (tab.isHome) tab.url else rewriteUrlForDesktopMode(tab.url, enabled)
                    if (tab.id == activeId && !tab.isHome && (tab.isDesktopMode != enabled || tab.url != nextUrl)) {
                        reloadCmd = WebViewCommand.ApplyDesktopModeAndReload(tab.id, enabled, nextUrl)
                    }
                    tab.copy(isDesktopMode = enabled, url = nextUrl)
                }
            }
        }
        reloadCmd?.let { webViewCommands.tryEmit(it) }
        tabController.persistTabs()
    }

    fun setBackgroundPlayEnabled(enabled: Boolean) = scope.launch {
        prefsRepo.setBackgroundPlayEnabled(enabled)
        webViewCommands.tryEmit(WebViewCommand.SetBackgroundPlay(tabController.currentTab().id, enabled))
        snackbarMessages.tryEmit(
            if (enabled) "Background play enabled — audio continues when minimized"
            else "Background play disabled"
        )
    }

    fun setForceContextMenuEnabled(enabled: Boolean) = scope.launch {
        prefsRepo.setForceContextMenuEnabled(enabled)
        val tab = tabController.currentTab()
        if (!tab.isHome) {
            val cleanHost = tab.displayHost.lowercase().removePrefix("www.")
            val existingOverride = siteSettings.value.firstOrNull { it.host.equals(cleanHost, ignoreCase = true) }
            if (existingOverride?.forceContextMenu != null) {
                launch(Dispatchers.IO) {
                    repository.upsertSiteSetting(
                        existingOverride.copy(forceContextMenu = enabled, updatedAt = System.currentTimeMillis())
                    )
                }
            }
            webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
        }
    }

    fun setCaptureMediaEnabled(enabled: Boolean) = scope.launch {
        prefsRepo.setCaptureMediaEnabled(enabled)
        val tab = tabController.currentTab()
        if (!tab.isHome && enabled) webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
    }

    fun setDnsConfig(provider: DnsProvider, customUrl: String) = scope.launch {
        DohHttpTransport.clearHostCache()
        DohTunnelProxy.syncWithWebView(provider, customUrl)
        prefsRepo.setDnsConfig(provider, customUrl)
    }

    fun toggleAllowlistForHost(host: String) {
        val clean = host.trim().lowercase().removePrefix("www.")
        if (clean.isBlank()) return
        scope.launch {
            val inDataStore = settings.value.allowlistedHosts.any {
                clean == it || clean.endsWith(".$it")
            }
            val siteOverride = siteSettings.value.firstOrNull { it.host.equals(clean, ignoreCase = true) }
            val currentlyAllowlisted = inDataStore || (siteOverride?.allowAds == true)
            if (currentlyAllowlisted) {
                prefsRepo.removeAllowlistHost(clean)
                if (siteOverride?.allowAds == true) {
                    launch(Dispatchers.IO) {
                        repository.upsertSiteSetting(
                            siteOverride.copy(allowAds = false, updatedAt = System.currentTimeMillis())
                        )
                    }
                }
            } else {
                prefsRepo.toggleAllowlistHost(clean)
            }
            val tab = tabController.currentTab()
            if (!tab.isHome) webViewCommands.tryEmit(WebViewCommand.Reload(tab.id))
        }
    }

    fun removeAllowlistHost(host: String) {
        val clean = host.trim().lowercase().removePrefix("www.")
        scope.launch {
            prefsRepo.removeAllowlistHost(clean)
            val siteOverride = siteSettings.value.firstOrNull { it.host.equals(clean, ignoreCase = true) }
            if (siteOverride?.allowAds == true) {
                launch(Dispatchers.IO) {
                    repository.upsertSiteSetting(
                        siteOverride.copy(allowAds = false, updatedAt = System.currentTimeMillis())
                    )
                }
            }
        }
    }

    fun clearAllBrowsingData() {
        scope.launch(Dispatchers.IO) { repository.clearHistory() }
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
        }
        webViewCommands.tryEmit(WebViewCommand.ClearAllWebData)
        snackbarMessages.tryEmit("Cache, cookies & history cleared")
    }

    fun prepareExit(rememberTabs: Boolean) {
        if (rememberTabs) {
            tabController.persistTabs()
        } else {
            scope.launch(Dispatchers.IO) {
                repository.clearSavedTabs()
            }
        }
    }
}
