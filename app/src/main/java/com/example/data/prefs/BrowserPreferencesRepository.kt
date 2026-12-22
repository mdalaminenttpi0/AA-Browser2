package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.audio.AudioDspMath
import com.example.audio.AudioEffectConfig
import com.example.audio.BUILT_IN_EQ_PRESETS
import com.example.audio.DEFAULT_SPEAKER_MASK
import com.example.audio.EqBandCount
import com.example.audio.EqDspEngine
import com.example.audio.ReverbRoom
import com.example.audio.clampEffectUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.browserDataStore: DataStore<Preferences> by preferencesDataStore(name = "aa_browse_prefs")

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class ThemeAccent(val label: String, val lightHex: Long, val darkHex: Long) {
    COBALT("Cobalt", 0xFF0F62FE, 0xFF38BDF8),
    EMERALD("Emerald", 0xFF059669, 0xFF34D399),
    CRIMSON("Crimson", 0xFFDC2626, 0xFFFB7185),
    AMBER("Amber", 0xFFD97706, 0xFFFBBF24),
    VIOLET("Violet", 0xFF7C3AED, 0xFFA78BFA),
    CUSTOM("Custom", 0xFF0F62FE, 0xFF38BDF8)
}

enum class WallpaperStyle(val label: String) {
    NONE("Solid"),
    DEFAULT_HERO("Horizon"),
    AURORA_MINT("Aurora Mint"),
    SUNSET_EMBER("Sunset Ember"),
    MIDNIGHT_NEBULA("Midnight Nebula"),
    CUSTOM_PHOTO("My Photo")
}

enum class AnimationStyle(val label: String, val subtitle: String) {
    NONE("Instant", "Zero motion, instant transitions"),
    SUBTLE("Smooth", "Gentle fade transitions"),
    SPRING("Expressive", "Bouncy springs & slide motion")
}

enum class BrowserIconEffect(val label: String, val subtitle: String) {
    NORMAL("Normal", "Clean classic browser icons"),
    FIRE("Blazing Fire", "Flickering flames & rising embers"),
    RAIN("Rain", "Falling raindrops & splash ripples"),
    SNOW("Snowfall", "Drifting snowflakes & frost glow"),
    LIGHTNING("Storm", "Crackling electric lightning arcs"),
    SPARKLE("Starlight", "Floating cosmic sparkles")
}

enum class TextStyleOption(val label: String, val sampleTag: String) {
    MODERN_SANS("Modern Sans", "Space Grotesk & Jakarta"),
    GEOMETRIC("Geometric", "Outfit Rounded"),
    EDITORIAL("Editorial Serif", "Playfair Display"),
    MONO("Monospace", "Roboto & JetBrains Mono"),
    SYSTEM("System Default", "Device Native")
}

enum class CornerStyle(val label: String, val cardRadiusDp: Int) {
    SHARP("Crisp", 6),
    BALANCED("Balanced", 16),
    PILL("Soft Pill", 26)
}

enum class SearchEngine(val label: String, val searchUrlTemplate: String) {
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    BRAVE("Brave Search", "https://search.brave.com/search?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s")
}

enum class DnsProvider(val label: String, val dohEndpoint: String, val subtitle: String) {
    SYSTEM("System Default", "", "Use network ISP / Android Private DNS"),
    ADGUARD("AdGuard DNS", "https://dns.adguard-dns.com/resolve", "Blocks ads & trackers at DNS level"),
    CLOUDFLARE("Cloudflare 1.1.1.1", "https://cloudflare-dns.com/dns-query", "Fast privacy-first DNS"),
    QUAD9("Quad9 Security", "https://dns.quad9.net:5053/dns-query", "Blocks malicious & phishing domains"),
    GOOGLE("Google DNS", "https://dns.google/resolve", "8.8.8.8 DoH resolver"),
    CUSTOM("Custom DoH", "", "Provide your own DoH JSON endpoint")
}

fun clampUiTextScale(scale: Float): Float = scale.coerceIn(0.85f, 1.35f)
fun clampWebTextZoom(zoom: Int): Int = zoom.coerceIn(75, 175)
fun clampWallpaperDim(dim: Float): Float = dim.coerceIn(0.0f, 0.75f)
fun clampWallpaperBlur(blur: Float): Float = blur.coerceIn(0f, 24f)
fun clampSurfaceOpacity(opacity: Float): Float = opacity.coerceIn(0.70f, 1.0f)

data class BrowserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val oledBlackMode: Boolean = false,
    val themeAccent: ThemeAccent = ThemeAccent.COBALT,
    val customAccentArgb: Long = 0xFF0F62FE,
    val wallpaperStyle: WallpaperStyle = WallpaperStyle.DEFAULT_HERO,
    val customWallpaperPath: String = "",
    val wallpaperDim: Float = 0.25f,
    val wallpaperBlur: Float = 0f,
    val animatedWallpaper: Boolean = true,
    val animationStyle: AnimationStyle = AnimationStyle.SPRING,
    val iconEffect: BrowserIconEffect = BrowserIconEffect.NORMAL,
    val uiTextScale: Float = 1.0f,
    val webTextZoom: Int = 100,
    val textStyleOption: TextStyleOption = TextStyleOption.MODERN_SANS,
    val cornerStyle: CornerStyle = CornerStyle.BALANCED,
    val surfaceOpacity: Float = 0.94f,
    val bottomAddressBar: Boolean = false,
    val singleLineToolbar: Boolean = true,
    val showNavBack: Boolean = true,
    val showNavForward: Boolean = true,
    val showNavHome: Boolean = false,
    val showNavDownload: Boolean = true,
    val searchEngine: SearchEngine = SearchEngine.DUCKDUCKGO,
    val adBlockEnabled: Boolean = true,
    val cosmeticFilterEnabled: Boolean = true,
    val javaScriptEnabled: Boolean = true,
    val forceDarkWebContent: Boolean = true,
    val desktopModeDefault: Boolean = false,
    val backgroundPlayEnabled: Boolean = false,
    val forceContextMenuEnabled: Boolean = false,
    val captureMediaEnabled: Boolean = true,
    val dnsProvider: DnsProvider = DnsProvider.SYSTEM,
    val customDnsUrl: String = "",
    val totalAdsBlocked: Long = 0L,
    val allowlistedHosts: Set<String> = emptySet(),
    val speedDialSeeded: Boolean = false,
    val safeBrowsingEnabled: Boolean = true,
    val httpsFirstEnabled: Boolean = true,
    val strictMixedContent: Boolean = false,
    val blockThirdPartyCookies: Boolean = false,
    val audioEffectConfig: AudioEffectConfig = AudioEffectConfig(enabled = true)
)

class BrowserPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val OLED_BLACK_MODE = booleanPreferencesKey("oled_black_mode")
        val THEME_ACCENT = stringPreferencesKey("theme_accent")
        val CUSTOM_ACCENT_ARGB = longPreferencesKey("custom_accent_argb")
        val WALLPAPER_STYLE = stringPreferencesKey("wallpaper_style")
        val CUSTOM_WALLPAPER_PATH = stringPreferencesKey("custom_wallpaper_path")
        val WALLPAPER_DIM = floatPreferencesKey("wallpaper_dim")
        val WALLPAPER_BLUR = floatPreferencesKey("wallpaper_blur")
        val ANIMATED_WALLPAPER = booleanPreferencesKey("animated_wallpaper")
        val ANIMATION_STYLE = stringPreferencesKey("animation_style")
        val ICON_EFFECT = stringPreferencesKey("icon_effect")
        val UI_TEXT_SCALE = floatPreferencesKey("ui_text_scale")
        val WEB_TEXT_ZOOM = intPreferencesKey("web_text_zoom")
        val TEXT_STYLE_OPTION = stringPreferencesKey("text_style_option")
        val CORNER_STYLE = stringPreferencesKey("corner_style")
        val SURFACE_OPACITY = floatPreferencesKey("surface_opacity")
        val BOTTOM_ADDRESS_BAR = booleanPreferencesKey("bottom_address_bar")
        val SINGLE_LINE_TOOLBAR = booleanPreferencesKey("single_line_toolbar")
        val SHOW_NAV_BACK = booleanPreferencesKey("show_nav_back")
        val SHOW_NAV_FORWARD = booleanPreferencesKey("show_nav_forward")
        val SHOW_NAV_HOME = booleanPreferencesKey("show_nav_home")
        val SHOW_NAV_DOWNLOAD = booleanPreferencesKey("show_nav_download")
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
        val AD_BLOCK_ENABLED = booleanPreferencesKey("ad_block_enabled")
        val COSMETIC_FILTER_ENABLED = booleanPreferencesKey("cosmetic_filter_enabled")
        val JAVASCRIPT_ENABLED = booleanPreferencesKey("javascript_enabled")
        val FORCE_DARK_WEB = booleanPreferencesKey("force_dark_web")
        val DESKTOP_MODE_DEFAULT = booleanPreferencesKey("desktop_mode_default")
        val BACKGROUND_PLAY = booleanPreferencesKey("background_play")
        val FORCE_CONTEXT_MENU = booleanPreferencesKey("force_context_menu")
        val CAPTURE_MEDIA = booleanPreferencesKey("capture_media")
        val DNS_PROVIDER = stringPreferencesKey("dns_provider")
        val CUSTOM_DNS_URL = stringPreferencesKey("custom_dns_url")
        val TOTAL_ADS_BLOCKED = longPreferencesKey("total_ads_blocked")
        val ALLOWLISTED_HOSTS = stringSetPreferencesKey("allowlisted_hosts")
        val SPEED_DIAL_SEEDED = booleanPreferencesKey("speed_dial_seeded")
        val SPEED_DIAL_ACCOUNT_WEATHER_SEEDED = booleanPreferencesKey("speed_dial_account_weather_seeded")
        val SAFE_BROWSING_ENABLED = booleanPreferencesKey("safe_browsing_enabled")
        val HTTPS_FIRST_ENABLED = booleanPreferencesKey("https_first_enabled")
        val STRICT_MIXED_CONTENT = booleanPreferencesKey("strict_mixed_content")
        val BLOCK_THIRD_PARTY_COOKIES = booleanPreferencesKey("block_third_party_cookies")
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_BAND_COUNT = intPreferencesKey("eq_band_count")
        val EQ_PRESET_ID = stringPreferencesKey("eq_preset_id")
        val EQ_BANDS_20_CSV = stringPreferencesKey("eq_bands_20_csv")
        val EQ_BASS_BOOST = floatPreferencesKey("eq_bass_boost")
        val EQ_VIRTUALIZER_3D = floatPreferencesKey("eq_virtualizer_3d")
        val EQ_LOUDNESS_GAIN = floatPreferencesKey("eq_loudness_gain")
        val EQ_REVERB_ROOM = stringPreferencesKey("eq_reverb_room")
        val EQ_SPEAKER_MASK = intPreferencesKey("eq_speaker_mask")
        val EQ_CUSTOM_PRESETS = stringPreferencesKey("eq_custom_presets")
        val EQ_DSP_ENGINE = stringPreferencesKey("eq_dsp_engine")
        val EQ_CLARITY_MIGRATED_V2 = booleanPreferencesKey("eq_clarity_migrated_v2")
    }

    val settingsFlow: Flow<BrowserSettings> = context.browserDataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.SYSTEM
        val accent = prefs[Keys.THEME_ACCENT]?.let { runCatching { ThemeAccent.valueOf(it) }.getOrNull() }
            ?: ThemeAccent.COBALT
        val wallpaper = prefs[Keys.WALLPAPER_STYLE]?.let { runCatching { WallpaperStyle.valueOf(it) }.getOrNull() }
            ?: WallpaperStyle.DEFAULT_HERO
        val animStyle = prefs[Keys.ANIMATION_STYLE]?.let { runCatching { AnimationStyle.valueOf(it) }.getOrNull() }
            ?: AnimationStyle.SPRING
        val iconEffect = prefs[Keys.ICON_EFFECT]?.let { runCatching { BrowserIconEffect.valueOf(it) }.getOrNull() }
            ?: BrowserIconEffect.NORMAL
        val textStyle = prefs[Keys.TEXT_STYLE_OPTION]?.let { runCatching { TextStyleOption.valueOf(it) }.getOrNull() }
            ?: TextStyleOption.MODERN_SANS
        val corners = prefs[Keys.CORNER_STYLE]?.let { runCatching { CornerStyle.valueOf(it) }.getOrNull() }
            ?: CornerStyle.BALANCED
        val engine = prefs[Keys.SEARCH_ENGINE]?.let { runCatching { SearchEngine.valueOf(it) }.getOrNull() }
            ?: SearchEngine.DUCKDUCKGO
        val dns = prefs[Keys.DNS_PROVIDER]?.let { runCatching { DnsProvider.valueOf(it) }.getOrNull() }
            ?: DnsProvider.SYSTEM

        BrowserSettings(
            themeMode = theme,
            oledBlackMode = prefs[Keys.OLED_BLACK_MODE] ?: false,
            themeAccent = accent,
            customAccentArgb = prefs[Keys.CUSTOM_ACCENT_ARGB] ?: 0xFF0F62FE,
            wallpaperStyle = wallpaper,
            customWallpaperPath = prefs[Keys.CUSTOM_WALLPAPER_PATH] ?: "",
            wallpaperDim = clampWallpaperDim(prefs[Keys.WALLPAPER_DIM] ?: 0.25f),
            wallpaperBlur = clampWallpaperBlur(prefs[Keys.WALLPAPER_BLUR] ?: 0f),
            animatedWallpaper = prefs[Keys.ANIMATED_WALLPAPER] ?: true,
            animationStyle = animStyle,
            iconEffect = iconEffect,
            uiTextScale = clampUiTextScale(prefs[Keys.UI_TEXT_SCALE] ?: 1.0f),
            webTextZoom = clampWebTextZoom(prefs[Keys.WEB_TEXT_ZOOM] ?: 100),
            textStyleOption = textStyle,
            cornerStyle = corners,
            surfaceOpacity = clampSurfaceOpacity(prefs[Keys.SURFACE_OPACITY] ?: 0.94f),
            bottomAddressBar = prefs[Keys.BOTTOM_ADDRESS_BAR] ?: false,
            singleLineToolbar = prefs[Keys.SINGLE_LINE_TOOLBAR] ?: true,
            showNavBack = prefs[Keys.SHOW_NAV_BACK] ?: true,
            showNavForward = prefs[Keys.SHOW_NAV_FORWARD] ?: true,
            showNavHome = false,
            showNavDownload = prefs[Keys.SHOW_NAV_DOWNLOAD] ?: true,
            searchEngine = engine,
            adBlockEnabled = prefs[Keys.AD_BLOCK_ENABLED] ?: true,
            cosmeticFilterEnabled = prefs[Keys.COSMETIC_FILTER_ENABLED] ?: true,
            javaScriptEnabled = prefs[Keys.JAVASCRIPT_ENABLED] ?: true,
            forceDarkWebContent = prefs[Keys.FORCE_DARK_WEB] ?: true,
            desktopModeDefault = prefs[Keys.DESKTOP_MODE_DEFAULT] ?: false,
            backgroundPlayEnabled = prefs[Keys.BACKGROUND_PLAY] ?: false,
            forceContextMenuEnabled = prefs[Keys.FORCE_CONTEXT_MENU] ?: false,
            captureMediaEnabled = prefs[Keys.CAPTURE_MEDIA] ?: true,
            dnsProvider = dns,
            customDnsUrl = prefs[Keys.CUSTOM_DNS_URL] ?: "",
            totalAdsBlocked = prefs[Keys.TOTAL_ADS_BLOCKED] ?: 0L,
            allowlistedHosts = prefs[Keys.ALLOWLISTED_HOSTS] ?: emptySet(),
            speedDialSeeded = prefs[Keys.SPEED_DIAL_SEEDED] ?: false,
            safeBrowsingEnabled = prefs[Keys.SAFE_BROWSING_ENABLED] ?: true,
            httpsFirstEnabled = prefs[Keys.HTTPS_FIRST_ENABLED] ?: true,
            strictMixedContent = prefs[Keys.STRICT_MIXED_CONTENT] ?: false,
            blockThirdPartyCookies = prefs[Keys.BLOCK_THIRD_PARTY_COOKIES] ?: false,
            audioEffectConfig = readAudioEffectConfig(prefs)
        )
    }

    private fun readAudioEffectConfig(prefs: Preferences): AudioEffectConfig {
        val defaultPreset = BUILT_IN_EQ_PRESETS.first { it.id == "3d_cinema" }
        val customPresets = AudioDspMath.decodeUserPresets(prefs[Keys.EQ_CUSTOM_PRESETS])
        val bandCount = EqBandCount.fromCount(prefs[Keys.EQ_BAND_COUNT] ?: EqBandCount.SIXTEEN.count)
        val presetId = prefs[Keys.EQ_PRESET_ID] ?: defaultPreset.id
        val bands20 = prefs[Keys.EQ_BANDS_20_CSV]?.let { AudioDspMath.decodeBandsCsv(it) }
            ?: defaultPreset.bands20Db
        val rawReverb = prefs[Keys.EQ_REVERB_ROOM]?.let {
            runCatching { ReverbRoom.valueOf(it) }.getOrNull()
        } ?: defaultPreset.reverbRoom
        val needsLegacyCinemaClarityFix = prefs[Keys.EQ_CLARITY_MIGRATED_V2] != true &&
            presetId == "3d_cinema" &&
            rawReverb == ReverbRoom.LARGE_ROOM
        val reverb = if (needsLegacyCinemaClarityFix) ReverbRoom.NONE else rawReverb
        val rawVirtualizer = clampEffectUnit(prefs[Keys.EQ_VIRTUALIZER_3D] ?: defaultPreset.virtualizer3D)
        val rawBass = clampEffectUnit(prefs[Keys.EQ_BASS_BOOST] ?: defaultPreset.bassBoost)
        val rawLoudness = clampEffectUnit(prefs[Keys.EQ_LOUDNESS_GAIN] ?: defaultPreset.loudnessGain)
        val dspEngine = prefs[Keys.EQ_DSP_ENGINE]?.let {
            runCatching { EqDspEngine.valueOf(it) }.getOrNull()
        } ?: EqDspEngine.AUTO
        return AudioEffectConfig(
            enabled = prefs[Keys.EQ_ENABLED] ?: true,
            bandCount = bandCount,
            presetId = presetId,
            bands20Db = bands20,
            bassBoost = if (needsLegacyCinemaClarityFix && rawBass > defaultPreset.bassBoost) defaultPreset.bassBoost else rawBass,
            virtualizer3D = if (needsLegacyCinemaClarityFix && rawVirtualizer > defaultPreset.virtualizer3D) defaultPreset.virtualizer3D else rawVirtualizer,
            loudnessGain = if (needsLegacyCinemaClarityFix && rawLoudness > defaultPreset.loudnessGain) defaultPreset.loudnessGain else rawLoudness,
            reverbRoom = reverb,
            speakerMask = (prefs[Keys.EQ_SPEAKER_MASK] ?: DEFAULT_SPEAKER_MASK) and 0xFF,
            customPresets = customPresets,
            dspEngine = dspEngine
        )
    }

    suspend fun migrateLegacyAudioClarityDefaultsIfNeeded() {
        context.browserDataStore.edit { prefs ->
            if (prefs[Keys.EQ_CLARITY_MIGRATED_V2] == true) return@edit
            val presetId = prefs[Keys.EQ_PRESET_ID] ?: "3d_cinema"
            val rawReverb = prefs[Keys.EQ_REVERB_ROOM]
            if (presetId == "3d_cinema" && rawReverb == ReverbRoom.LARGE_ROOM.name) {
                val defaultPreset = BUILT_IN_EQ_PRESETS.first { it.id == "3d_cinema" }
                prefs[Keys.EQ_REVERB_ROOM] = ReverbRoom.NONE.name
                val virt = prefs[Keys.EQ_VIRTUALIZER_3D]
                if (virt != null && virt > defaultPreset.virtualizer3D) {
                    prefs[Keys.EQ_VIRTUALIZER_3D] = defaultPreset.virtualizer3D
                }
                val bass = prefs[Keys.EQ_BASS_BOOST]
                if (bass != null && bass > defaultPreset.bassBoost) {
                    prefs[Keys.EQ_BASS_BOOST] = defaultPreset.bassBoost
                }
                val loud = prefs[Keys.EQ_LOUDNESS_GAIN]
                if (loud != null && loud > defaultPreset.loudnessGain) {
                    prefs[Keys.EQ_LOUDNESS_GAIN] = defaultPreset.loudnessGain
                }
            }
            prefs[Keys.EQ_CLARITY_MIGRATED_V2] = true
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.browserDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setOledBlackMode(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.OLED_BLACK_MODE] = enabled }
    }

    suspend fun setThemeAccent(accent: ThemeAccent) {
        context.browserDataStore.edit { it[Keys.THEME_ACCENT] = accent.name }
    }

    suspend fun setCustomAccentArgb(argb: Long) {
        context.browserDataStore.edit {
            it[Keys.CUSTOM_ACCENT_ARGB] = argb
            it[Keys.THEME_ACCENT] = ThemeAccent.CUSTOM.name
        }
    }

    suspend fun setWallpaperStyle(style: WallpaperStyle) {
        context.browserDataStore.edit { it[Keys.WALLPAPER_STYLE] = style.name }
    }

    suspend fun setCustomWallpaperPath(path: String) {
        context.browserDataStore.edit {
            it[Keys.CUSTOM_WALLPAPER_PATH] = path
            it[Keys.WALLPAPER_STYLE] = WallpaperStyle.CUSTOM_PHOTO.name
        }
    }

    suspend fun setWallpaperDim(dim: Float) {
        context.browserDataStore.edit { it[Keys.WALLPAPER_DIM] = clampWallpaperDim(dim) }
    }

    suspend fun setWallpaperBlur(blur: Float) {
        context.browserDataStore.edit { it[Keys.WALLPAPER_BLUR] = clampWallpaperBlur(blur) }
    }

    suspend fun setAnimatedWallpaper(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.ANIMATED_WALLPAPER] = enabled }
    }

    suspend fun setAnimationStyle(style: AnimationStyle) {
        context.browserDataStore.edit { it[Keys.ANIMATION_STYLE] = style.name }
    }

    suspend fun setIconEffect(effect: BrowserIconEffect) {
        context.browserDataStore.edit { it[Keys.ICON_EFFECT] = effect.name }
    }

    suspend fun setUiTextScale(scale: Float) {
        context.browserDataStore.edit { it[Keys.UI_TEXT_SCALE] = clampUiTextScale(scale) }
    }

    suspend fun setWebTextZoom(zoom: Int) {
        context.browserDataStore.edit { it[Keys.WEB_TEXT_ZOOM] = clampWebTextZoom(zoom) }
    }

    suspend fun setTextStyleOption(option: TextStyleOption) {
        context.browserDataStore.edit { it[Keys.TEXT_STYLE_OPTION] = option.name }
    }

    suspend fun setCornerStyle(style: CornerStyle) {
        context.browserDataStore.edit { it[Keys.CORNER_STYLE] = style.name }
    }

    suspend fun setSurfaceOpacity(opacity: Float) {
        context.browserDataStore.edit { it[Keys.SURFACE_OPACITY] = clampSurfaceOpacity(opacity) }
    }

    suspend fun setBottomAddressBar(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.BOTTOM_ADDRESS_BAR] = enabled }
    }

    suspend fun setSingleLineToolbar(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.SINGLE_LINE_TOOLBAR] = enabled }
    }

    suspend fun setShowNavBack(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.SHOW_NAV_BACK] = enabled }
    }

    suspend fun setShowNavForward(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.SHOW_NAV_FORWARD] = enabled }
    }

    suspend fun setShowNavHome(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.SHOW_NAV_HOME] = enabled }
    }

    suspend fun setShowNavDownload(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.SHOW_NAV_DOWNLOAD] = enabled }
    }

    suspend fun applyThemePreset(
        themeMode: ThemeMode,
        oledBlackMode: Boolean,
        themeAccent: ThemeAccent,
        wallpaperStyle: WallpaperStyle,
        animatedWallpaper: Boolean,
        animationStyle: AnimationStyle,
        textStyleOption: TextStyleOption,
        cornerStyle: CornerStyle
    ) {
        context.browserDataStore.edit {
            it[Keys.THEME_MODE] = themeMode.name
            it[Keys.OLED_BLACK_MODE] = oledBlackMode
            it[Keys.THEME_ACCENT] = themeAccent.name
            it[Keys.WALLPAPER_STYLE] = wallpaperStyle.name
            it[Keys.ANIMATED_WALLPAPER] = animatedWallpaper
            it[Keys.ANIMATION_STYLE] = animationStyle.name
            it[Keys.TEXT_STYLE_OPTION] = textStyleOption.name
            it[Keys.CORNER_STYLE] = cornerStyle.name
        }
    }

    suspend fun resetThemeToDefaults() {
        context.browserDataStore.edit {
            it[Keys.THEME_MODE] = ThemeMode.SYSTEM.name
            it[Keys.OLED_BLACK_MODE] = false
            it[Keys.THEME_ACCENT] = ThemeAccent.COBALT.name
            it[Keys.CUSTOM_ACCENT_ARGB] = 0xFF0F62FE
            it[Keys.WALLPAPER_STYLE] = WallpaperStyle.DEFAULT_HERO.name
            it[Keys.CUSTOM_WALLPAPER_PATH] = ""
            it[Keys.WALLPAPER_DIM] = 0.25f
            it[Keys.WALLPAPER_BLUR] = 0f
            it[Keys.ANIMATED_WALLPAPER] = true
            it[Keys.ANIMATION_STYLE] = AnimationStyle.SPRING.name
            it[Keys.ICON_EFFECT] = BrowserIconEffect.NORMAL.name
            it[Keys.UI_TEXT_SCALE] = 1.0f
            it[Keys.WEB_TEXT_ZOOM] = 100
            it[Keys.TEXT_STYLE_OPTION] = TextStyleOption.MODERN_SANS.name
            it[Keys.CORNER_STYLE] = CornerStyle.BALANCED.name
            it[Keys.SURFACE_OPACITY] = 0.94f
            it[Keys.BOTTOM_ADDRESS_BAR] = false
            it[Keys.SINGLE_LINE_TOOLBAR] = true
            it[Keys.SHOW_NAV_BACK] = true
            it[Keys.SHOW_NAV_FORWARD] = true
            it[Keys.SHOW_NAV_HOME] = false
            it[Keys.SHOW_NAV_DOWNLOAD] = true
        }
    }

    suspend fun setSearchEngine(engine: SearchEngine) {
        context.browserDataStore.edit { it[Keys.SEARCH_ENGINE] = engine.name }
    }

    suspend fun setAdBlockEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.AD_BLOCK_ENABLED] = enabled }
    }

    suspend fun setCosmeticFilterEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.COSMETIC_FILTER_ENABLED] = enabled }
    }

    suspend fun setJavaScriptEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.JAVASCRIPT_ENABLED] = enabled }
    }

    suspend fun setForceDarkWebContent(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.FORCE_DARK_WEB] = enabled }
    }

    suspend fun setDesktopModeDefault(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.DESKTOP_MODE_DEFAULT] = enabled }
    }

    suspend fun setBackgroundPlayEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.BACKGROUND_PLAY] = enabled }
    }

    suspend fun setForceContextMenuEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.FORCE_CONTEXT_MENU] = enabled }
    }

    suspend fun setCaptureMediaEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.CAPTURE_MEDIA] = enabled }
    }

    suspend fun setDnsConfig(provider: DnsProvider, customUrl: String) {
        context.browserDataStore.edit {
            it[Keys.DNS_PROVIDER] = provider.name
            it[Keys.CUSTOM_DNS_URL] = customUrl.trim()
        }
    }

    suspend fun setSafeBrowsingEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.SAFE_BROWSING_ENABLED] = enabled }
    }

    suspend fun setHttpsFirstEnabled(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.HTTPS_FIRST_ENABLED] = enabled }
    }

    suspend fun setStrictMixedContent(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.STRICT_MIXED_CONTENT] = enabled }
    }

    suspend fun setBlockThirdPartyCookies(enabled: Boolean) {
        context.browserDataStore.edit { it[Keys.BLOCK_THIRD_PARTY_COOKIES] = enabled }
    }

    suspend fun incrementBlockedCount(delta: Long = 1L) {
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.TOTAL_ADS_BLOCKED] ?: 0L
            prefs[Keys.TOTAL_ADS_BLOCKED] = current + delta
        }
    }

    suspend fun toggleAllowlistHost(host: String) {
        val normalized = host.lowercase().removePrefix("www.")
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.ALLOWLISTED_HOSTS] ?: emptySet()
            prefs[Keys.ALLOWLISTED_HOSTS] = if (current.contains(normalized)) {
                current - normalized
            } else {
                current + normalized
            }
        }
    }

    suspend fun removeAllowlistHost(host: String) {
        val normalized = host.lowercase().removePrefix("www.")
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.ALLOWLISTED_HOSTS] ?: emptySet()
            prefs[Keys.ALLOWLISTED_HOSTS] = current - normalized
        }
    }

    suspend fun setSpeedDialSeeded(seeded: Boolean) {
        context.browserDataStore.edit { it[Keys.SPEED_DIAL_SEEDED] = seeded }
    }

    suspend fun isAccountWeatherFoldersSeededOnce(): Boolean {
        return context.browserDataStore.data.first()[Keys.SPEED_DIAL_ACCOUNT_WEATHER_SEEDED] == true
    }

    suspend fun markAccountWeatherFoldersSeeded() {
        context.browserDataStore.edit { it[Keys.SPEED_DIAL_ACCOUNT_WEATHER_SEEDED] = true }
    }

    suspend fun updateAudioEffectConfig(transform: (AudioEffectConfig) -> AudioEffectConfig) {
        context.browserDataStore.edit { prefs ->
            val current = readAudioEffectConfig(prefs)
            val next = transform(current)
            prefs[Keys.EQ_ENABLED] = next.enabled
            prefs[Keys.EQ_BAND_COUNT] = next.bandCount.count
            prefs[Keys.EQ_PRESET_ID] = next.presetId
            prefs[Keys.EQ_BANDS_20_CSV] = AudioDspMath.encodeBandsCsv(next.bands20Db)
            prefs[Keys.EQ_BASS_BOOST] = clampEffectUnit(next.bassBoost)
            prefs[Keys.EQ_VIRTUALIZER_3D] = clampEffectUnit(next.virtualizer3D)
            prefs[Keys.EQ_LOUDNESS_GAIN] = clampEffectUnit(next.loudnessGain)
            prefs[Keys.EQ_REVERB_ROOM] = next.reverbRoom.name
            prefs[Keys.EQ_SPEAKER_MASK] = next.speakerMask and 0xFF
            prefs[Keys.EQ_CUSTOM_PRESETS] = AudioDspMath.encodeUserPresets(next.customPresets)
            prefs[Keys.EQ_DSP_ENGINE] = next.dspEngine.name
            prefs[Keys.EQ_CLARITY_MIGRATED_V2] = true
        }
    }

    suspend fun applyImportedSettings(imported: BrowserSettings) {
        context.browserDataStore.edit {
            it[Keys.THEME_MODE] = imported.themeMode.name
            it[Keys.OLED_BLACK_MODE] = imported.oledBlackMode
            it[Keys.THEME_ACCENT] = imported.themeAccent.name
            it[Keys.CUSTOM_ACCENT_ARGB] = imported.customAccentArgb
            it[Keys.WALLPAPER_STYLE] = imported.wallpaperStyle.name
            it[Keys.WALLPAPER_DIM] = clampWallpaperDim(imported.wallpaperDim)
            it[Keys.WALLPAPER_BLUR] = clampWallpaperBlur(imported.wallpaperBlur)
            it[Keys.ANIMATED_WALLPAPER] = imported.animatedWallpaper
            it[Keys.ANIMATION_STYLE] = imported.animationStyle.name
            it[Keys.ICON_EFFECT] = imported.iconEffect.name
            it[Keys.UI_TEXT_SCALE] = clampUiTextScale(imported.uiTextScale)
            it[Keys.WEB_TEXT_ZOOM] = clampWebTextZoom(imported.webTextZoom)
            it[Keys.TEXT_STYLE_OPTION] = imported.textStyleOption.name
            it[Keys.CORNER_STYLE] = imported.cornerStyle.name
            it[Keys.SURFACE_OPACITY] = clampSurfaceOpacity(imported.surfaceOpacity)
            it[Keys.BOTTOM_ADDRESS_BAR] = imported.bottomAddressBar
            it[Keys.SINGLE_LINE_TOOLBAR] = imported.singleLineToolbar
            it[Keys.SHOW_NAV_BACK] = imported.showNavBack
            it[Keys.SHOW_NAV_FORWARD] = imported.showNavForward
            it[Keys.SHOW_NAV_HOME] = imported.showNavHome
            it[Keys.SHOW_NAV_DOWNLOAD] = imported.showNavDownload
            it[Keys.SEARCH_ENGINE] = imported.searchEngine.name
            it[Keys.AD_BLOCK_ENABLED] = imported.adBlockEnabled
            it[Keys.COSMETIC_FILTER_ENABLED] = imported.cosmeticFilterEnabled
            it[Keys.JAVASCRIPT_ENABLED] = imported.javaScriptEnabled
            it[Keys.FORCE_DARK_WEB] = imported.forceDarkWebContent
            it[Keys.DESKTOP_MODE_DEFAULT] = imported.desktopModeDefault
            it[Keys.BACKGROUND_PLAY] = imported.backgroundPlayEnabled
            it[Keys.FORCE_CONTEXT_MENU] = imported.forceContextMenuEnabled
            it[Keys.CAPTURE_MEDIA] = imported.captureMediaEnabled
            it[Keys.DNS_PROVIDER] = imported.dnsProvider.name
            it[Keys.CUSTOM_DNS_URL] = imported.customDnsUrl.trim()
            it[Keys.ALLOWLISTED_HOSTS] = imported.allowlistedHosts
            it[Keys.SAFE_BROWSING_ENABLED] = imported.safeBrowsingEnabled
            it[Keys.HTTPS_FIRST_ENABLED] = imported.httpsFirstEnabled
            it[Keys.STRICT_MIXED_CONTENT] = imported.strictMixedContent
            it[Keys.BLOCK_THIRD_PARTY_COOKIES] = imported.blockThirdPartyCookies
            val eq = imported.audioEffectConfig
            it[Keys.EQ_ENABLED] = eq.enabled
            it[Keys.EQ_BAND_COUNT] = eq.bandCount.count
            it[Keys.EQ_PRESET_ID] = eq.presetId
            it[Keys.EQ_BANDS_20_CSV] = AudioDspMath.encodeBandsCsv(eq.bands20Db)
            it[Keys.EQ_BASS_BOOST] = clampEffectUnit(eq.bassBoost)
            it[Keys.EQ_VIRTUALIZER_3D] = clampEffectUnit(eq.virtualizer3D)
            it[Keys.EQ_LOUDNESS_GAIN] = clampEffectUnit(eq.loudnessGain)
            it[Keys.EQ_REVERB_ROOM] = eq.reverbRoom.name
            it[Keys.EQ_SPEAKER_MASK] = eq.speakerMask and 0xFF
            it[Keys.EQ_CUSTOM_PRESETS] = AudioDspMath.encodeUserPresets(eq.customPresets)
            it[Keys.EQ_DSP_ENGINE] = eq.dspEngine.name
            it[Keys.EQ_CLARITY_MIGRATED_V2] = true
        }
    }
}
