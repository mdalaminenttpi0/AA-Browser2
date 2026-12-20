package com.example.browser

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.example.data.local.SiteSettingEntity
import com.example.data.prefs.BrowserSettings

internal data class BrowserUserAgents(
    val chromeVersion: String,
    val chromeMajorVersion: String,
    val desktopUserAgent: String,
    val mobileUserAgent: String
)

internal fun buildBrowserUserAgents(defaultUa: String): BrowserUserAgents {
    val versionMatch = Regex("""Chrome/(\d+(?:\.\d+)*)""").find(defaultUa)
    val chromeVersion = versionMatch?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() } ?: "131.0.0.0"
    val major = chromeVersion.substringBefore('.').ifBlank { "131" }
    val desktopUa =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVersion Safari/537.36"
    val cleanedMobile = defaultUa
        .replace(Regex("""\s*;\s*wv\b"""), "")
        .replace(Regex("""Version/\S+\s+"""), "")
        .replace(Regex("""\s{2,}"""), " ")
        .trim()
        .ifBlank {
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVersion Mobile Safari/537.36"
        }
    return BrowserUserAgents(
        chromeVersion = chromeVersion,
        chromeMajorVersion = major,
        desktopUserAgent = desktopUa,
        mobileUserAgent = cleanedMobile
    )
}

internal fun isCloudflareVerificationUrl(url: String): Boolean {
    val lower = url.lowercase()
    return lower.contains("://challenges.cloudflare.com") ||
        lower.contains("/cdn-cgi/") ||
        lower.contains("__cf_chl_")
}

@SuppressLint("SetJavaScriptEnabled")
internal fun applyWebSettingsIfChanged(
    pool: WebViewPool,
    tabId: String,
    webView: WebView,
    settings: BrowserSettings,
    siteOverride: SiteSettingEntity?,
    isIncognito: Boolean,
    isDesktopMode: Boolean,
    isDarkTheme: Boolean
) {
    val effectiveJs = siteOverride?.jsEnabled ?: settings.javaScriptEnabled
    val effectiveDesktop = siteOverride?.desktopMode ?: isDesktopMode
    val forceDark = isDarkTheme && settings.forceDarkWebContent
    val desired = AppliedWebConfig(
        javaScriptEnabled = effectiveJs,
        isIncognito = isIncognito,
        isDesktopMode = effectiveDesktop,
        forceDarkWeb = forceDark,
        textZoom = settings.webTextZoom
    )
    if (pool.hasAppliedConfig(tabId, desired)) return

    val ws = webView.settings
    ws.javaScriptEnabled = desired.javaScriptEnabled
    ws.domStorageEnabled = true
    ws.databaseEnabled = true
    ws.textZoom = desired.textZoom
    ws.builtInZoomControls = true
    ws.displayZoomControls = false
    ws.useWideViewPort = true
    ws.loadWithOverviewMode = true
    ws.setSupportZoom(true)
    ws.allowFileAccess = true
    ws.mediaPlaybackRequiresUserGesture = false
    ws.setSupportMultipleWindows(true)
    ws.javaScriptCanOpenWindowsAutomatically = false
    ws.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
    ws.cacheMode = if (desired.isIncognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT

    runCatching {
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, true)
    }

    suppressRequestedWithHeaderIfSupported(ws)

    if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION)) {
        runCatching {
            WebSettingsCompat.setWebAuthenticationSupport(
                ws,
                WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_FOR_APP
            )
        }
    }

    enableBackForwardCacheIfSupported(ws)

    applyUserAgentAndHints(webView.context, ws, desired.isDesktopMode)

    if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
        runCatching {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(ws, desired.forceDarkWeb)
        }
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ws.isAlgorithmicDarkeningAllowed = desired.forceDarkWeb
    }

    pool.setAppliedConfig(tabId, desired)
}

@SuppressLint("RestrictedApi")
private fun suppressRequestedWithHeaderIfSupported(ws: WebSettings) {
    if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
        runCatching {
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(ws, emptySet())
        }
    }
}

@androidx.annotation.OptIn(WebSettingsCompat.ExperimentalBackForwardCache::class)
private fun enableBackForwardCacheIfSupported(ws: WebSettings) {
    if (WebViewFeature.isFeatureSupported(WebViewFeature.BACK_FORWARD_CACHE)) {
        runCatching {
            WebSettingsCompat.setBackForwardCacheEnabled(ws, true)
        }
    }
}

internal fun applyUserAgentAndHints(
    context: Context,
    ws: WebSettings,
    isDesktopMode: Boolean
) {
    val defaultUa = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull().orEmpty()
    val uas = buildBrowserUserAgents(defaultUa)
    val targetUa = if (isDesktopMode) uas.desktopUserAgent else uas.mobileUserAgent
    if (ws.userAgentString != targetUa) {
        ws.userAgentString = targetUa
    }
    ws.useWideViewPort = true
    ws.loadWithOverviewMode = true

    if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
        runCatching {
            val brands = listOf(
                UserAgentMetadata.BrandVersion.Builder()
                    .setBrand("Google Chrome")
                    .setMajorVersion(uas.chromeMajorVersion)
                    .setFullVersion(uas.chromeVersion)
                    .build(),
                UserAgentMetadata.BrandVersion.Builder()
                    .setBrand("Chromium")
                    .setMajorVersion(uas.chromeMajorVersion)
                    .setFullVersion(uas.chromeVersion)
                    .build(),
                UserAgentMetadata.BrandVersion.Builder()
                    .setBrand("Not(A:Brand")
                    .setMajorVersion("24")
                    .setFullVersion("24.0.0.0")
                    .build()
            )
            val meta = if (isDesktopMode) {
                UserAgentMetadata.Builder()
                    .setBrandVersionList(brands)
                    .setFullVersion(uas.chromeVersion)
                    .setPlatform("Linux")
                    .setArchitecture("x86_64")
                    .setBitness(64)
                    .setMobile(false)
                    .setModel("")
                    .build()
            } else {
                UserAgentMetadata.Builder()
                    .setBrandVersionList(brands)
                    .setFullVersion(uas.chromeVersion)
                    .setPlatform("Android")
                    .setMobile(true)
                    .build()
            }
            WebSettingsCompat.setUserAgentMetadata(ws, meta)
        }
    }
}

internal fun desktopActiveModeForUrl(
    url: String,
    tab: BrowserTab,
    siteSettings: List<SiteSettingEntity>
): Boolean {
    val host = runCatching { Uri.parse(url).host?.lowercase()?.removePrefix("www.") }.getOrNull()
    val override = host?.let { h -> siteSettings.firstOrNull { it.host.equals(h, ignoreCase = true) } }
    return override?.desktopMode ?: tab.isDesktopMode
}
