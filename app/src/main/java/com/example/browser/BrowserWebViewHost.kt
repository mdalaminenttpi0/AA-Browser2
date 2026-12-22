package com.example.browser

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.print.PrintAttributes
import android.print.PrintManager
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SafeBrowsingResponse
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs
import kotlinx.coroutines.delay
import com.example.adblock.AdBlockEngine
import com.example.adblock.BlockedRequestLog
import com.example.audio.AudioDspMath
import com.example.audio.AudioEffectConfig
import com.example.data.local.CosmeticRuleEntity
import com.example.data.local.CustomAdRuleEntity
import com.example.data.local.ExtensionEntity
import com.example.data.local.SiteSettingEntity
import com.example.data.local.UserscriptEntity
import com.example.data.prefs.BrowserSettings
import com.example.extensions.ChromeExtensionEngine
import com.example.extensions.ChromeExtensionManager
import com.example.extensions.ExtensionJsBridge
import com.example.extensions.ExtensionRuntimeBus
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class LinkContextAction(
    val url: String,
    val isImage: Boolean
)

internal data class AppliedWebConfig(
    val javaScriptEnabled: Boolean,
    val isIncognito: Boolean,
    val isDesktopMode: Boolean,
    val forceDarkWeb: Boolean,
    val textZoom: Int,
    val safeBrowsingEnabled: Boolean,
    val strictMixedContent: Boolean,
    val blockThirdPartyCookies: Boolean,
    val isLocalDoc: Boolean,
    val isGoogleAuthMode: Boolean = false,
    val useRealChromeProfile: Boolean = false
)

private val mainTeardownHandler: Handler by lazy { Handler(Looper.getMainLooper()) }
private val teardownStartedWebViews = java.util.Collections.synchronizedMap(
    java.util.WeakHashMap<WebView, Boolean>()
)

internal fun safeDestroyWebView(wv: WebView, rendererAlreadyGone: Boolean = false) {
    if (teardownStartedWebViews.put(wv, true) == true) return
    (wv as? BackgroundPlayWebView)?.let {
        it.isDestroyedSafely = true
        it.keepAliveInBackground = false
    }
    val performTeardown = {
        runCatching { (wv.parent as? ViewGroup)?.removeView(wv) }
        runCatching { wv.webChromeClient = null }
        if (!rendererAlreadyGone) {
            runCatching { wv.stopLoading() }
            runCatching { wv.onPause() }
        }
        runCatching { wv.removeAllViews() }
        // Defer destroy() until the current WebViewClient/IPC callback stack finishes unwinding
        mainTeardownHandler.post {
            runCatching { wv.destroy() }
        }
    }
    if (Looper.myLooper() == Looper.getMainLooper()) {
        performTeardown()
    } else {
        mainTeardownHandler.post { performTeardown() }
    }
}

private class BackgroundPlayWebView(context: Context) : WebView(context) {
    @Volatile
    var isDestroyedSafely: Boolean = false

    var keepAliveInBackground: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (isAttachedToWindow && !isDestroyedSafely) {
                if (value) {
                    super.onWindowVisibilityChanged(VISIBLE)
                    super.onVisibilityChanged(this, VISIBLE)
                    super.onScreenStateChanged(SCREEN_STATE_ON)
                } else {
                    super.onWindowVisibilityChanged(windowVisibility)
                    super.onVisibilityChanged(this, visibility)
                }
            }
        }

    override fun onWindowVisibilityChanged(visibility: Int) {
        if (keepAliveInBackground && !isDestroyedSafely) {
            super.onWindowVisibilityChanged(VISIBLE)
        } else {
            super.onWindowVisibilityChanged(visibility)
        }
    }

    override fun dispatchWindowVisibilityChanged(visibility: Int) {
        if (keepAliveInBackground && !isDestroyedSafely) {
            super.dispatchWindowVisibilityChanged(VISIBLE)
        } else {
            super.dispatchWindowVisibilityChanged(visibility)
        }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        if (keepAliveInBackground && !isDestroyedSafely) {
            super.onVisibilityChanged(changedView, VISIBLE)
        } else {
            super.onVisibilityChanged(changedView, visibility)
        }
    }

    override fun onScreenStateChanged(screenState: Int) {
        if (keepAliveInBackground && !isDestroyedSafely && screenState != SCREEN_STATE_ON) {
            super.onScreenStateChanged(SCREEN_STATE_ON)
        } else {
            super.onScreenStateChanged(screenState)
        }
    }
}

internal enum class ReloadLoopAction {
    ALLOW,
    ENABLE_COMPAT_BYPASS,
    STOP_LOOP
}

class WebViewPool {
    private data class InitialLoadRecord(
        val url: String,
        val desktopMode: Boolean,
        val atMs: Long
    )

    private data class DesktopRewriteRecord(
        val url: String,
        val host: String?,
        val registrableDomain: String?,
        val atMs: Long
    )

    private data class ReloadBurstState(
        val key: String,
        val timestamps: MutableList<Long>,
        val compatUntilMs: Long = 0L,
        val circuitOpenUntilMs: Long = 0L
    )

    private val views = mutableStateMapOf<String, WebView>()
    private val savedStates = mutableMapOf<String, Bundle>()
    private val lastUsedOrder = mutableListOf<String>()
    private val appliedConfigs = mutableMapOf<String, AppliedWebConfig>()
    private val activeStateTrack = mutableMapOf<String, Boolean>()
    private val tapSnapshots = ConcurrentHashMap<String, TapTargetSnapshot>()
    private val bypassedDirectLoads = ConcurrentHashMap<String, Pair<String, Long>>()
    private val recentInitialLoads = ConcurrentHashMap<String, InitialLoadRecord>()
    private val activeNavigationUrls = ConcurrentHashMap<String, String>()
    private val extBridgeTokens = ConcurrentHashMap<String, String>()
    private val autoHttpsUpgrades = ConcurrentHashMap<String, Pair<String, Long>>()
    private val desktopRewriteCooldown = ConcurrentHashMap<String, DesktopRewriteRecord>()
    private val reloadBurstStates = ConcurrentHashMap<String, ReloadBurstState>()
    private val lastVisitedHistoryUrl = ConcurrentHashMap<String, String>()
    private var lastBackgroundPlayApplied: Boolean? = null
    internal var isAppInBackground: Boolean = false
        private set
    @Volatile
    private var lastMediaTabId: String? = null

    internal fun setExtensionBridgeToken(tabId: String, token: String) {
        extBridgeTokens[tabId] = token
    }

    internal fun getExtensionBridgeToken(tabId: String): String = extBridgeTokens[tabId].orEmpty()

    internal fun markActiveNavigationUrl(tabId: String, url: String) {
        if (url.isNotBlank() && url != "about:blank") {
            activeNavigationUrls[tabId] = url
        }
    }

    internal fun getActiveNavigationUrl(tabId: String): String? = activeNavigationUrls[tabId]

    internal fun markAutoHttpsUpgrade(tabId: String, upgradedUrl: String, nowMs: Long = System.currentTimeMillis()) {
        if (upgradedUrl.isNotBlank()) {
            autoHttpsUpgrades[tabId] = upgradedUrl to nowMs
            WebSecurityPolicy.markAutoUpgradedUrl(upgradedUrl, nowMs)
        }
    }

    internal fun wasRecentlyAutoUpgradedHost(
        tabId: String,
        url: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (WebSecurityPolicy.wasRecentlyAutoUpgraded(url, nowMs)) {
            return true
        }
        val (upgraded, atMs) = autoHttpsUpgrades[tabId] ?: return false
        if ((nowMs - atMs) !in 0L..30_000L) {
            autoHttpsUpgrades.remove(tabId)
            return false
        }
        val h1 = HiddenLinkGuard.extractHost(upgraded) ?: return false
        val h2 = HiddenLinkGuard.extractHost(url) ?: return false
        return h1 == h2 || HiddenLinkGuard.sameSiteRegistrableDomain(h1, h2)
    }

    internal fun consumeIfAutoHttpsUpgrade(tabId: String, failingUrl: String): String? {
        val entry = autoHttpsUpgrades[tabId] ?: return null
        val upgraded = entry.first
        return if (HiddenLinkGuard.urlsLooselyMatch(upgraded, failingUrl)) {
            autoHttpsUpgrades.remove(tabId)
            WebSecurityPolicy.downgradeHttpsToHttp(failingUrl)
        } else {
            null
        }
    }

    internal fun allowDesktopRewrite(
        tabId: String,
        rewrittenUrl: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val host = HiddenLinkGuard.extractHost(rewrittenUrl)
        val regDomain = HiddenLinkGuard.registrableDomain(host)
        val prev = desktopRewriteCooldown[tabId]
        if (prev != null && (nowMs - prev.atMs) in 0L..30_000L) {
            val sameTarget = HiddenLinkGuard.urlsLooselyMatch(prev.url, rewrittenUrl) ||
                (host != null && prev.host == host) ||
                (regDomain != null && prev.registrableDomain == regDomain)
            if (sameTarget) {
                return false
            }
        }
        desktopRewriteCooldown[tabId] = DesktopRewriteRecord(
            url = rewrittenUrl,
            host = host,
            registrableDomain = regDomain,
            atMs = nowMs
        )
        return true
    }

    internal fun clearDesktopRewriteCooldown(tabId: String) {
        desktopRewriteCooldown.remove(tabId)
    }

    private fun reloadLoopKeyFor(url: String): String? {
        if (url.isBlank() ||
            url.equals("about:blank", ignoreCase = true) ||
            url.startsWith("aa://", ignoreCase = true) ||
            url.startsWith("chrome-error://", ignoreCase = true) ||
            url.startsWith("file://", ignoreCase = true) ||
            url.startsWith("content://", ignoreCase = true)
        ) {
            return null
        }
        val host = HiddenLinkGuard.extractHost(url)
        return HiddenLinkGuard.registrableDomain(host)
            ?: HiddenLinkGuard.normalizeUrlForMatch(url)
            ?: url.substringBefore('#').lowercase(java.util.Locale.ROOT)
    }

    internal fun recordNavigationAndCheckLoop(
        tabId: String,
        url: String,
        nowMs: Long = System.currentTimeMillis()
    ): ReloadLoopAction {
        val key = reloadLoopKeyFor(url) ?: return ReloadLoopAction.ALLOW
        val existing = reloadBurstStates[tabId]
        if (existing != null && existing.key != key) {
            val nextState = ReloadBurstState(key = key, timestamps = mutableListOf(nowMs))
            reloadBurstStates[tabId] = nextState
            return ReloadLoopAction.ALLOW
        }
        val timestamps = existing?.timestamps?.toMutableList() ?: mutableListOf()
        timestamps.removeAll { ts -> (nowMs - ts) !in 0L..8_000L }
        timestamps.add(nowMs)

        val prevCompatUntil = existing?.compatUntilMs ?: 0L
        val prevCircuitUntil = existing?.circuitOpenUntilMs ?: 0L

        if (nowMs < prevCircuitUntil || timestamps.size >= 6) {
            val openUntil = maxOf(prevCircuitUntil, nowMs + 15_000L)
            val compatUntil = maxOf(prevCompatUntil, nowMs + 60_000L)
            reloadBurstStates[tabId] = ReloadBurstState(
                key = key,
                timestamps = timestamps,
                compatUntilMs = compatUntil,
                circuitOpenUntilMs = openUntil
            )
            return ReloadLoopAction.STOP_LOOP
        }

        val recentShortCount = timestamps.count { ts -> (nowMs - ts) in 0L..6_000L }
        if (nowMs < prevCompatUntil || recentShortCount >= 3) {
            val compatUntil = maxOf(prevCompatUntil, nowMs + 60_000L)
            reloadBurstStates[tabId] = ReloadBurstState(
                key = key,
                timestamps = timestamps,
                compatUntilMs = compatUntil,
                circuitOpenUntilMs = 0L
            )
            return ReloadLoopAction.ENABLE_COMPAT_BYPASS
        }

        reloadBurstStates[tabId] = ReloadBurstState(
            key = key,
            timestamps = timestamps,
            compatUntilMs = 0L,
            circuitOpenUntilMs = 0L
        )
        return ReloadLoopAction.ALLOW
    }

    internal fun isLoopCompatMode(
        tabId: String,
        url: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val key = reloadLoopKeyFor(url) ?: return false
        val state = reloadBurstStates[tabId] ?: return false
        return state.key == key && nowMs < state.compatUntilMs
    }

    internal fun resetReloadLoopGuard(tabId: String) {
        reloadBurstStates.remove(tabId)
    }

    internal fun markVisitedHistoryUrl(tabId: String, url: String) {
        val normalized = url.substringBefore('#')
        if (normalized.isNotBlank()) {
            lastVisitedHistoryUrl[tabId] = normalized
        }
    }

    internal fun shouldInjectForVisitedHistory(tabId: String, url: String): Boolean {
        val normalized = url.substringBefore('#')
        if (normalized.isBlank()) return false
        val prev = lastVisitedHistoryUrl[tabId]
        if (prev == normalized) return false
        lastVisitedHistoryUrl[tabId] = normalized
        return true
    }

    internal fun markMediaTabActive(tabId: String) {
        lastMediaTabId = tabId
    }

    internal fun updateTapSnapshot(tabId: String, mainUrl: String?, isTrap: Boolean) {
        tapSnapshots[tabId] = TapTargetSnapshot(
            mainUrl = mainUrl?.takeIf { it.isNotBlank() },
            isTrap = isTrap,
            capturedAtMs = System.currentTimeMillis()
        )
    }

    internal fun getTapSnapshot(tabId: String): TapTargetSnapshot? = tapSnapshots[tabId]

    internal fun clearTapSnapshot(tabId: String) {
        tapSnapshots.remove(tabId)
    }

    internal fun markDirectLoadUrl(tabId: String, url: String) {
        if (url.isNotBlank()) {
            bypassedDirectLoads[tabId] = url to System.currentTimeMillis()
        }
    }

    internal fun consumeDirectLoadUrl(tabId: String, url: String): Boolean {
        val entry = bypassedDirectLoads[tabId] ?: return false
        val (storedUrl, atMs) = entry
        if (System.currentTimeMillis() - atMs > 4500L) {
            bypassedDirectLoads.remove(tabId, entry)
            return false
        }
        return if (HiddenLinkGuard.urlsLooselyMatch(storedUrl, url)) {
            bypassedDirectLoads.remove(tabId, entry)
            true
        } else {
            false
        }
    }

    internal fun markInitialLoadForTesting(
        tabId: String,
        url: String,
        desktopMode: Boolean,
        atMs: Long = System.currentTimeMillis()
    ) {
        if (url.isNotBlank()) {
            recentInitialLoads[tabId] = InitialLoadRecord(url, desktopMode, atMs)
        }
    }

    internal fun consumeDuplicateInitialLoad(
        tabId: String,
        url: String,
        expectedDesktopMode: Boolean? = null,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val entry = recentInitialLoads[tabId] ?: return false
        if ((nowMs - entry.atMs) !in 0L..4000L) {
            recentInitialLoads.remove(tabId, entry)
            return false
        }
        if (expectedDesktopMode != null && entry.desktopMode != expectedDesktopMode) {
            return false
        }
        return if (url.isNotBlank() && HiddenLinkGuard.urlsLooselyMatch(entry.url, url)) {
            recentInitialLoads.remove(tabId, entry)
            true
        } else {
            false
        }
    }

    fun getOrCreate(
        context: Context,
        tab: BrowserTab,
        backgroundPlay: Boolean,
        beforeInitialLoad: (WebView) -> Unit = {},
        configure: (WebView) -> Unit
    ): WebView {
        markUsed(tab.id)
        val existing = views[tab.id]
        if (existing != null) {
            (existing as? BackgroundPlayWebView)?.keepAliveInBackground = backgroundPlay
            updateActiveStates(tab.id, backgroundPlay)
            return existing
        }

        val maxLive = when {
            isLowRamDevice(context) -> if (backgroundPlay) 2 else 1
            backgroundPlay -> 3
            else -> DEFAULT_MAX_LIVE_WEBVIEWS
        }
        evictOldestIfNeeded(keepTabId = tab.id, maxLive = maxLive)

        val webView = BackgroundPlayWebView(context).apply {
            keepAliveInBackground = backgroundPlay
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        configure(webView)
        // Apply WebSettings (including Desktop User-Agent and viewport flags) BEFORE initial loadUrl/restoreState
        beforeInitialLoad(webView)
        views[tab.id] = webView
        updateActiveStates(tab.id, backgroundPlay)

        val savedBundle = savedStates.remove(tab.id)
        if (savedBundle != null) {
            webView.restoreState(savedBundle)
        } else if (!tab.isHome) {
            val effectiveDesktop = appliedConfigs[tab.id]?.isDesktopMode ?: tab.isDesktopMode
            markDirectLoadUrl(tab.id, tab.url)
            markActiveNavigationUrl(tab.id, tab.url)
            recentInitialLoads[tab.id] = InitialLoadRecord(tab.url, effectiveDesktop, System.currentTimeMillis())
            webView.loadUrl(tab.url)
        }
        return webView
    }

    fun get(tabId: String): WebView? = views[tabId]

    internal fun setAppliedConfig(tabId: String, config: AppliedWebConfig) {
        appliedConfigs[tabId] = config
    }

    internal fun getAppliedConfig(tabId: String): AppliedWebConfig? = appliedConfigs[tabId]

    internal fun hasAppliedConfig(tabId: String, config: AppliedWebConfig): Boolean {
        return appliedConfigs[tabId] == config
    }

    fun destroy(tabId: String, rendererAlreadyGone: Boolean = false) {
        lastUsedOrder.remove(tabId)
        savedStates.remove(tabId)
        appliedConfigs.remove(tabId)
        activeStateTrack.remove(tabId)
        tapSnapshots.remove(tabId)
        bypassedDirectLoads.remove(tabId)
        recentInitialLoads.remove(tabId)
        activeNavigationUrls.remove(tabId)
        extBridgeTokens.remove(tabId)
        autoHttpsUpgrades.remove(tabId)
        desktopRewriteCooldown.remove(tabId)
        reloadBurstStates.remove(tabId)
        lastVisitedHistoryUrl.remove(tabId)
        ExtensionRuntimeBus.unregisterTabWebView(tabId)
        views.remove(tabId)?.let { wv ->
            (wv.context.applicationContext as? com.example.AABrowseApplication)
                ?.audioEffectManager
                ?.setWebAudioDspActive(tabId, false)
            teardownWebView(wv, rendererAlreadyGone = rendererAlreadyGone)
        }
    }

    fun clearAllCaches() {
        views.values.forEach { it.clearCache(true) }
    }

    fun destroyAll() {
        lastUsedOrder.clear()
        savedStates.clear()
        appliedConfigs.clear()
        activeStateTrack.clear()
        tapSnapshots.clear()
        bypassedDirectLoads.clear()
        recentInitialLoads.clear()
        activeNavigationUrls.clear()
        extBridgeTokens.clear()
        autoHttpsUpgrades.clear()
        desktopRewriteCooldown.clear()
        reloadBurstStates.clear()
        lastVisitedHistoryUrl.clear()
        views.keys.forEach { ExtensionRuntimeBus.unregisterTabWebView(it) }
        lastBackgroundPlayApplied = null
        isAppInBackground = false
        val snapshot = views.values.toList()
        views.clear()
        snapshot.forEach { wv ->
            teardownWebView(wv, rendererAlreadyGone = false)
        }
    }

    private fun teardownWebView(wv: WebView, rendererAlreadyGone: Boolean) {
        safeDestroyWebView(wv, rendererAlreadyGone = rendererAlreadyGone)
    }

    fun trimInactiveTabs(keepTabId: String? = null) {
        val protectedIds = buildSet {
            if (!keepTabId.isNullOrBlank()) add(keepTabId)
            lastMediaTabId?.let { if (it.isNotBlank()) add(it) }
            lastUsedOrder.lastOrNull()?.let { add(it) }
        }
        val toEvict = views.keys.filter { it !in protectedIds }
        toEvict.forEach { candidateId ->
            val wv = views.remove(candidateId) ?: return@forEach
            ExtensionRuntimeBus.unregisterTabWebView(candidateId)
            appliedConfigs.remove(candidateId)
            activeStateTrack.remove(candidateId)
            val bundle = Bundle()
            runCatching { wv.saveState(bundle) }
            if (!bundle.isEmpty) {
                savedStates[candidateId] = bundle
            }
            teardownWebView(wv, rendererAlreadyGone = false)
        }
    }

    private fun markUsed(tabId: String) {
        lastUsedOrder.remove(tabId)
        lastUsedOrder.add(tabId)
    }

    fun prepareForBackground(backgroundPlay: Boolean) {
        isAppInBackground = true
        val mediaId = lastMediaTabId
        views.forEach { (id, wv) ->
            val isMediaTarget = backgroundPlay && (id == mediaId || (mediaId == null && views.size == 1))
            (wv as? BackgroundPlayWebView)?.keepAliveInBackground = isMediaTarget
            if (isMediaTarget) {
                wv.onResume()
                wv.resumeTimers()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                }
                wv.evaluateJavascript(buildBackgroundPlayJs(enabled = true, inBackground = true), null)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
            }
        }
    }

    fun onAppBackgrounded(backgroundPlay: Boolean) {
        isAppInBackground = true
        activeStateTrack.clear()
        lastBackgroundPlayApplied = null
        val mediaId = lastMediaTabId
        views.forEach { (id, wv) ->
            val isMediaTarget = backgroundPlay && (id == mediaId || (mediaId == null && views.size == 1))
            (wv as? BackgroundPlayWebView)?.keepAliveInBackground = isMediaTarget
            if (isMediaTarget) {
                wv.keepScreenOn = false
                wv.onResume()
                wv.resumeTimers()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                }
                wv.evaluateJavascript(buildBackgroundPlayJs(enabled = true, inBackground = true), null)
                listOf(150L, 500L).forEach { delayMs ->
                    wv.postDelayed({
                        val bpView = wv as? BackgroundPlayWebView
                        if (isAppInBackground && bpView?.isDestroyedSafely != true && bpView?.keepAliveInBackground == true) {
                            wv.onResume()
                            wv.resumeTimers()
                            wv.evaluateJavascript("window.__aaResumeBgMedia && window.__aaResumeBgMedia();", null)
                        }
                    }, delayMs)
                }
            } else {
                wv.keepScreenOn = false
                wv.evaluateJavascript("window.__aaInBg = false;", null)
                wv.onPause()
                if (!backgroundPlay || mediaId == null) {
                    wv.pauseTimers()
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
                }
            }
        }
    }

    fun onAppForegrounded(activeTabId: String, backgroundPlay: Boolean) {
        isAppInBackground = false
        views.values.forEach { wv ->
            (wv as? BackgroundPlayWebView)?.keepAliveInBackground = backgroundPlay
            wv.resumeTimers()
            wv.evaluateJavascript("window.__aaInBg = false;", null)
        }
        updateActiveStates(activeTabId, backgroundPlay)
        views[activeTabId]?.evaluateJavascript(
            "window.__aaReportMediaState && window.__aaReportMediaState(true);",
            null
        )
    }

    fun stopBackgroundPlayAndPauseMedia() {
        val stopJs = """
            (function() {
                window.__aaBgPlay = false;
                window.__aaInBg = false;
                document.querySelectorAll('video, audio').forEach(function(el) {
                    el.__aaWantPlay = false;
                    try {
                        if (window.__aaOrigMediaPause) {
                            window.__aaOrigMediaPause.call(el);
                        } else {
                            el.pause();
                        }
                    } catch (_) {}
                });
            })();
        """.trimIndent()
        views.values.forEach { wv ->
            (wv as? BackgroundPlayWebView)?.keepAliveInBackground = false
            wv.evaluateJavascript(stopJs, null)
        }
        if (isAppInBackground) {
            onAppBackgrounded(backgroundPlay = false)
        }
    }

    fun controlBackgroundMedia(
        command: String,
        preferredTabId: String? = null,
        seekPosMs: Long = -1L
    ) {
        val quotedCmd = JSONObject.quote(command)
        val argExpr = if (seekPosMs >= 0L) (seekPosMs / 1000.0).toString() else "undefined"
        val isBroadcastAll = command == BackgroundMediaService.CMD_PAUSE ||
            command == BackgroundMediaService.CMD_DUCK_START ||
            command == BackgroundMediaService.CMD_DUCK_END

        val targetViews: Collection<WebView> = if (isBroadcastAll) {
            views.values
        } else {
            val chosen = preferredTabId?.let { views[it] }
                ?: lastMediaTabId?.let { views[it] }
            if (chosen != null) listOf(chosen) else views.values
        }

        val wakeWebView = command == BackgroundMediaService.CMD_PLAY ||
            command == BackgroundMediaService.CMD_TOGGLE ||
            command == BackgroundMediaService.CMD_REWIND ||
            command == BackgroundMediaService.CMD_FORWARD ||
            command == BackgroundMediaService.CMD_SEEK

        targetViews.forEach { wv ->
            wv.post {
                if (wakeWebView) {
                    wv.onResume()
                    wv.resumeTimers()
                }
                val fallbackInit = buildBackgroundPlayJs(
                    enabled = (wv as? BackgroundPlayWebView)?.keepAliveInBackground == true,
                    inBackground = isAppInBackground
                )
                val script = """
                    if (!window.__aaControlBgMedia) { $fallbackInit }
                    window.__aaControlBgMedia && window.__aaControlBgMedia($quotedCmd, $argExpr);
                """.trimIndent()
                wv.evaluateJavascript(script, null)
            }
        }
    }

    fun applyBackgroundPlayToAll(activeTabId: String, enabled: Boolean) {
        views.values.forEach { wv ->
            (wv as? BackgroundPlayWebView)?.keepAliveInBackground = enabled
            wv.resumeTimers()
        }
        updateActiveStates(activeTabId, enabled)
        val js = buildBackgroundPlayJs(enabled = enabled, inBackground = isAppInBackground)
        views.values.forEach { wv ->
            wv.evaluateJavascript(js, null)
        }
    }

    fun dispatchAudioDspConfig(config: AudioEffectConfig) {
        val payloadJson = AudioDspMath.toWebAudioPayloadJson(config)
        val fullInitJs = buildWebAudioDspJs(config)
        views.values.forEach { wv ->
            wv.post {
                val u = wv.url.orEmpty()
                if (u.isNotBlank() && u != "about:blank" && !u.startsWith("chrome-error://")) {
                    wv.evaluateJavascript(
                        "if(window.__aaUpdateDspConfig){window.__aaUpdateDspConfig($payloadJson);}else{$fullInitJs}",
                        null
                    )
                }
            }
        }
    }

    fun syncParkedViews(
        parkContainer: ViewGroup,
        visibleTabId: String?,
        backgroundPlay: Boolean
    ) {
        val visibleView = visibleTabId?.let { views[it] }
        if (!backgroundPlay) {
            for (i in parkContainer.childCount - 1 downTo 0) {
                val child = parkContainer.getChildAt(i)
                if (child !== visibleView) {
                    parkContainer.removeViewAt(i)
                }
            }
            return
        }

        val liveViewSet = views.values.toHashSet()
        for (i in parkContainer.childCount - 1 downTo 0) {
            val child = parkContainer.getChildAt(i)
            if (!liveViewSet.contains(child) || child === visibleView) {
                parkContainer.removeViewAt(i)
            }
        }

        views.forEach { (tabId, wv) ->
            if (tabId == visibleTabId) return@forEach
            (wv as? BackgroundPlayWebView)?.keepAliveInBackground = true
            if (wv.parent !== parkContainer) {
                (wv.parent as? ViewGroup)?.removeView(wv)
                wv.layoutParams = FrameLayout.LayoutParams(1, 1)
                parkContainer.addView(wv)
                wv.onResume()
                wv.resumeTimers()
                wv.evaluateJavascript(
                    buildBackgroundPlayJs(enabled = true, inBackground = isAppInBackground),
                    null
                )
                wv.postDelayed({
                    val bpView = wv as? BackgroundPlayWebView
                    if (bpView?.isDestroyedSafely != true && bpView?.keepAliveInBackground == true) {
                        wv.onResume()
                        wv.resumeTimers()
                        wv.evaluateJavascript(
                            "window.__aaResumeBgMedia && window.__aaResumeBgMedia();",
                            null
                        )
                    }
                }, 120L)
            }
        }
    }

    private fun updateActiveStates(activeTabId: String, backgroundPlay: Boolean) {
        val bgChanged = lastBackgroundPlayApplied != backgroundPlay
        lastBackgroundPlayApplied = backgroundPlay
        val mediaId = lastMediaTabId
        views.forEach { (id, wv) ->
            val isMediaAlive = backgroundPlay && id == mediaId
            val shouldBeActive = (id == activeTabId || isMediaAlive)
            (wv as? BackgroundPlayWebView)?.keepAliveInBackground = isMediaAlive
            if (!bgChanged && activeStateTrack[id] == shouldBeActive) return@forEach
            activeStateTrack[id] = shouldBeActive
            if (shouldBeActive) {
                wv.onResume()
                wv.resumeTimers()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                }
            } else {
                wv.keepScreenOn = false
                wv.onPause()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
                }
            }
        }
    }

    private fun evictOldestIfNeeded(keepTabId: String, maxLive: Int) {
        while (views.size >= maxLive) {
            val candidateId = lastUsedOrder.firstOrNull { it != keepTabId && views.containsKey(it) }
                ?: break
            val wv = views.remove(candidateId) ?: break
            ExtensionRuntimeBus.unregisterTabWebView(candidateId)
            appliedConfigs.remove(candidateId)
            activeStateTrack.remove(candidateId)
            val bundle = Bundle()
            wv.saveState(bundle)
            savedStates[candidateId] = bundle
            teardownWebView(wv, rendererAlreadyGone = false)
        }
    }

    companion object {
        private const val DEFAULT_MAX_LIVE_WEBVIEWS = 2

        private fun isLowRamDevice(context: Context): Boolean {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            return am?.isLowRamDevice == true
        }
    }
}

private class PullToRefreshWebContainer(context: Context) : FrameLayout(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val density = resources.displayMetrics.density
    private val triggerThresholdPx = 72f * density
    private val maxPullPx = 116f * density

    var pullEnabled: Boolean = true
    var isRefreshing: Boolean = false
    var onPullFractionChanged: (Float) -> Unit = {}
    var onRefreshTriggered: () -> Unit = {}
    var onUserInteraction: () -> Unit = {}

    private var startedAtTop = false
    private var isDragging = false
    private var downX = 0f
    private var downY = 0f
    private var dragStartY = 0f
    private var currentPullPx = 0f

    private fun findWebView(): WebView? {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child is WebView) return child
        }
        return null
    }

    private fun hasVerticalScrollAbove(): Boolean {
        val wv = findWebView() ?: return true
        return wv.scrollY > 0 || wv.canScrollVertically(-1)
    }

    private fun resetPullState() {
        startedAtTop = false
        isDragging = false
        currentPullPx = 0f
        onPullFractionChanged(0f)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                onUserInteraction()
                isDragging = false
                currentPullPx = 0f
                downX = ev.x
                downY = ev.y
                startedAtTop = pullEnabled && !isRefreshing && !hasVerticalScrollAbove()
                return false
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (isDragging) {
                    resetPullState()
                } else {
                    startedAtTop = false
                }
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!pullEnabled || isRefreshing || !startedAtTop || ev.pointerCount > 1) {
                    return false
                }
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (dy < -touchSlop) {
                    startedAtTop = false
                    return false
                }
                if (dy > touchSlop * 1.4f && dy > abs(dx) * 1.35f) {
                    if (!hasVerticalScrollAbove()) {
                        isDragging = true
                        dragStartY = ev.y
                        parent?.requestDisallowInterceptTouchEvent(true)
                        return true
                    } else {
                        startedAtTop = false
                    }
                }
                return false
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                startedAtTop = false
                isDragging = false
                return false
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!isDragging) return super.onTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (ev.pointerCount > 1 || !pullEnabled) {
                    resetPullState()
                    return false
                }
                val rawDelta = (ev.y - dragStartY).coerceAtLeast(0f)
                currentPullPx = (rawDelta * 0.52f).coerceIn(0f, maxPullPx)
                onPullFractionChanged((currentPullPx / triggerThresholdPx).coerceIn(0f, 1.35f))
                return true
            }
            MotionEvent.ACTION_UP -> {
                val shouldRefresh = currentPullPx >= triggerThresholdPx && pullEnabled && !isRefreshing
                resetPullState()
                if (shouldRefresh) {
                    onRefreshTriggered()
                } else {
                    performClick()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                resetPullState()
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}

private class AABrowseJsBridge(
    private val tabId: String,
    private val onElementPicked: (tabId: String, host: String, selector: String) -> Unit,
    private val onLoginSubmittedCallback: (tabId: String, pageUrl: String, username: String, password: String) -> Unit,
    private val onLoginFormPresenceCallback: (tabId: String, hasPasswordField: Boolean) -> Unit,
    private val onMediaPlayingCallback: (tabId: String, isPlaying: Boolean) -> Unit,
    private val onMediaProgressCallback: (tabId: String, isPlaying: Boolean, positionMs: Long, durationMs: Long) -> Unit,
    private val onWebAudioDspActiveCallback: (tabId: String, active: Boolean) -> Unit,
    private val onTapTargetCapturedCallback: (tabId: String, mainUrl: String?, isTrap: Boolean) -> Unit,
    private val onHiddenLinkDetectedCallback: (tabId: String, hiddenUrl: String, mainUrl: String?) -> Unit,
    private val onChromeWebStoreInstallCallback: (tabId: String) -> Unit
) {
    @JavascriptInterface
    fun onElementSelected(host: String, selector: String) {
        onElementPicked(tabId, host, selector)
    }

    @JavascriptInterface
    fun onLoginSubmitted(pageUrl: String, username: String, password: String) {
        if (HiddenLinkGuard.isHttpOrHttps(pageUrl)) {
            onLoginSubmittedCallback(tabId, pageUrl.trim(), username, password)
        }
    }

    @JavascriptInterface
    fun onLoginFormPresence(hasPasswordField: Boolean) {
        onLoginFormPresenceCallback(tabId, hasPasswordField)
    }

    @JavascriptInterface
    fun onMediaPlaying(isPlaying: Boolean) {
        onMediaPlayingCallback(tabId, isPlaying)
    }

    @JavascriptInterface
    fun onMediaProgress(isPlaying: Boolean, positionMs: Long, durationMs: Long) {
        onMediaProgressCallback(tabId, isPlaying, positionMs, durationMs)
    }

    @JavascriptInterface
    fun onWebAudioDspActive(active: Boolean) {
        onWebAudioDspActiveCallback(tabId, active)
    }

    @JavascriptInterface
    fun onTapTargetCaptured(mainUrl: String, isTrap: Boolean) {
        val cleanMain = mainUrl.trim().takeIf { HiddenLinkGuard.isHttpOrHttps(it) }
        onTapTargetCapturedCallback(tabId, cleanMain, isTrap)
    }

    @JavascriptInterface
    fun onHiddenLinkDetected(hiddenUrl: String, mainUrl: String) {
        if (HiddenLinkGuard.isHttpOrHttps(hiddenUrl)) {
            val cleanMain = mainUrl.trim().takeIf { HiddenLinkGuard.isHttpOrHttps(it) }
            onHiddenLinkDetectedCallback(tabId, hiddenUrl.trim(), cleanMain)
        }
    }

    @JavascriptInterface
    fun onChromeWebStoreInstallRequested() {
        onChromeWebStoreInstallCallback(tabId)
    }
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
fun BrowserWebViewHost(
    pool: WebViewPool,
    activeTab: BrowserTab,
    settings: BrowserSettings,
    audioEffectConfig: AudioEffectConfig = settings.audioEffectConfig,
    customAdRules: List<CustomAdRuleEntity>,
    siteSettings: List<SiteSettingEntity>,
    cosmeticRules: List<CosmeticRuleEntity>,
    userscripts: List<UserscriptEntity>,
    extensions: List<ExtensionEntity>,
    isDarkTheme: Boolean,
    adBlockEngine: AdBlockEngine,
    onPageStarted: (String, String, Boolean, Boolean) -> Unit,
    onPageFinished: (String, String, String?, Boolean, Boolean) -> Unit,
    onProgressChanged: (String, Int) -> Unit,
    onReceivedTitle: (String, String) -> Unit,
    onReceivedIcon: (String, Bitmap?) -> Unit,
    onNavigationChanged: (String, Boolean, Boolean) -> Unit,
    onVisitedHistoryUpdated: (String, String, Boolean, Boolean) -> Unit = { _, _, _, _ -> },
    onRequestBlocked: (String, BlockedRequestLog) -> Unit,
    onResourceCaptured: (String, CapturedResource) -> Unit,
    onBulkMediaDiscovered: (String, List<CapturedResource>) -> Unit,
    onDownloadRequested: (url: String, userAgent: String?, contentDisposition: String?, mimeType: String?) -> Unit,
    onInstallCrxUrl: (String) -> Unit,
    onInstallChromeStoreExtension: (String) -> Unit = {},
    onOpenUrlInNewTab: (String) -> Unit,
    onHiddenLinkRequested: (tabId: String, hiddenUrl: String, mainUrl: String?) -> Unit = { _, _, _ -> },
    onPageLoadError: (tabId: String, error: WebLoadError) -> Unit = { _, _ -> },
    onReloadLoopDetected: (tabId: String, url: String) -> Unit = { _, _ -> },
    onFindMatchesUpdated: (Int, Int) -> Unit,
    onLongPressLink: (LinkContextAction) -> Unit,
    onElementPicked: (String, String, String) -> Unit,
    onLoginSubmitted: (String, String, String, String) -> Unit,
    onLoginFormPresence: (String, Boolean) -> Unit,
    onMediaPlayingChanged: (String, Boolean) -> Unit = { _, _ -> },
    onMediaProgressChanged: (tabId: String, isPlaying: Boolean, positionMs: Long, durationMs: Long) -> Unit = { _, _, _, _ -> },
    onShowFullscreenView: (View, WebChromeClient.CustomViewCallback) -> Unit,
    onHideFullscreenView: () -> Unit,
    onRenderProcessCrashed: (String) -> Unit,
    onPullToRefresh: () -> Unit = {},
    isHostedActive: Boolean = true,
    modifier: Modifier = Modifier
) {
    val appContext = LocalContext.current.applicationContext
    val latestSettings by rememberUpdatedState(settings)
    val latestAudioEffectConfig by rememberUpdatedState(audioEffectConfig)
    val latestCustomRules by rememberUpdatedState(customAdRules)
    val latestSiteSettings by rememberUpdatedState(siteSettings)
    val latestCosmeticRules by rememberUpdatedState(cosmeticRules)
    val latestUserscripts by rememberUpdatedState(userscripts)
    val latestExtensions by rememberUpdatedState(extensions)
    val extensionRuntimeVersion by ExtensionRuntimeBus.runtimeVersion.collectAsStateWithLifecycle()
    val cachedExtDnrPatterns = remember(extensions) {
        ChromeExtensionManager.extractDnrBlockPatterns(extensions)
    }
    val latestExtDnrPatterns by rememberUpdatedState(cachedExtDnrPatterns)
    val cachedExtDnrRules = remember(extensions, extensionRuntimeVersion) {
        ChromeExtensionManager.extractDnrRules(appContext, extensions)
    }
    val latestExtDnrRules by rememberUpdatedState(cachedExtDnrRules)
    val latestDark by rememberUpdatedState(isDarkTheme)
    val latestTab by rememberUpdatedState(activeTab)
    val latestOnPullToRefresh by rememberUpdatedState(onPullToRefresh)
    val latestIsHostedActive by rememberUpdatedState(isHostedActive)
    val latestOnOpenUrlInNewTab by rememberUpdatedState(onOpenUrlInNewTab)
    val latestOnHiddenLinkRequested by rememberUpdatedState(onHiddenLinkRequested)
    val latestOnPageLoadError by rememberUpdatedState(onPageLoadError)
    val latestOnReloadLoopDetected by rememberUpdatedState(onReloadLoopDetected)
    val latestOnInstallChromeStoreExtension by rememberUpdatedState(onInstallChromeStoreExtension)
    val latestOnVisitedHistoryUpdated by rememberUpdatedState(onVisitedHistoryUpdated)

    var pullFraction by remember(activeTab.id) { mutableFloatStateOf(0f) }
    var pullRefreshing by remember(activeTab.id) { mutableStateOf(false) }
    var activeAuthPopup by remember(activeTab.id) { mutableStateOf<AuthPopupSession?>(null) }

    LaunchedEffect(settings.dnsProvider, settings.customDnsUrl) {
        DohTunnelProxy.syncWithWebView(settings.dnsProvider, settings.customDnsUrl)
    }

    LaunchedEffect(pullRefreshing) {
        if (pullRefreshing) {
            delay(450L)
            val startMs = System.currentTimeMillis()
            while (latestTab.isLoading && System.currentTimeMillis() - startMs < 4500L) {
                delay(120L)
            }
            pullRefreshing = false
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx -> PullToRefreshWebContainer(ctx) },
            update = { container ->
                if (!latestIsHostedActive) return@AndroidView
                val tab = latestTab
                container.pullEnabled = !tab.isHome && !tab.isElementPickerActive && !tab.hasRenderCrash
                container.isRefreshing = pullRefreshing
                container.onPullFractionChanged = { fraction -> pullFraction = fraction }
                container.onUserInteraction = { pool.resetReloadLoopGuard(tab.id) }
                container.onRefreshTriggered = {
                    pool.resetReloadLoopGuard(tab.id)
                    pullFraction = 0f
                    pullRefreshing = true
                    latestOnPullToRefresh()
                }
                if (tab.hasRenderCrash) return@AndroidView

                val currentHost = tab.displayHost.lowercase().removePrefix("www.")
                val siteOverride = latestSiteSettings.firstOrNull {
                    it.host.equals(currentHost, ignoreCase = true)
                }

                val webView = pool.getOrCreate(
                    context = container.context,
                    tab = tab,
                    backgroundPlay = latestSettings.backgroundPlayEnabled,
                    beforeInitialLoad = { wv ->
                        DohTunnelProxy.syncWithWebView(
                            latestSettings.dnsProvider,
                            latestSettings.customDnsUrl
                        )
                        applyWebSettingsIfChanged(
                            pool = pool,
                            tabId = tab.id,
                            webView = wv,
                            settings = latestSettings,
                            siteOverride = siteOverride,
                            isIncognito = tab.isIncognito,
                            isDesktopMode = tab.isDesktopMode,
                            isDarkTheme = latestDark,
                            currentUrl = tab.url
                        )
                    }
                ) { wv ->
                    val seenCapturedUrls = java.util.Collections.synchronizedSet(HashSet<String>())
                    val extBridgeToken = UUID.randomUUID().toString()
                    pool.setExtensionBridgeToken(tab.id, extBridgeToken)
                    runCatching {
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(wv, !latestSettings.blockThirdPartyCookies)
                    }
                    val appAudioManager = (container.context.applicationContext as? com.example.AABrowseApplication)?.audioEffectManager
                    wv.addJavascriptInterface(
                        AABrowseJsBridge(
                            tabId = tab.id,
                            onElementPicked = { tId, host, selector ->
                                wv.post { onElementPicked(tId, host, selector) }
                            },
                            onLoginSubmittedCallback = { tId, url, user, pass ->
                                wv.post { onLoginSubmitted(tId, url, user, pass) }
                            },
                            onLoginFormPresenceCallback = { tId, hasPwd ->
                                wv.post { onLoginFormPresence(tId, hasPwd) }
                            },
                            onMediaPlayingCallback = { tId, playing ->
                                wv.post {
                                    wv.keepScreenOn = playing
                                    if (playing) {
                                        pool.markMediaTabActive(tId)
                                    } else {
                                        appAudioManager?.setWebAudioDspActive(tId, false)
                                    }
                                    onMediaPlayingChanged(tId, playing)
                                }
                            },
                            onMediaProgressCallback = { tId, playing, posMs, durMs ->
                                wv.post {
                                    if (playing) pool.markMediaTabActive(tId)
                                    onMediaProgressChanged(tId, playing, posMs, durMs)
                                }
                            },
                            onWebAudioDspActiveCallback = { tId, active ->
                                appAudioManager?.setWebAudioDspActive(tId, active)
                            },
                            onTapTargetCapturedCallback = { tId, mainUrl, isTrap ->
                                pool.updateTapSnapshot(tId, mainUrl, isTrap)
                            },
                            onHiddenLinkDetectedCallback = { tId, hiddenUrl, mainUrl ->
                                wv.post {
                                    latestOnHiddenLinkRequested(tId, hiddenUrl, mainUrl)
                                }
                            },
                            onChromeWebStoreInstallCallback = { _ ->
                                wv.post {
                                    val curUrl = wv.url.orEmpty()
                                    if (ChromeExtensionManager.isChromeWebStoreUrl(curUrl)) {
                                        val extId = ChromeExtensionManager.extractChromeExtensionId(curUrl)
                                        if (extId != null) {
                                            latestOnInstallChromeStoreExtension(extId)
                                        }
                                    }
                                }
                            }
                        ),
                        "AABrowseBridge"
                    )
                    ExtensionRuntimeBus.registerTabWebView(tab.id, wv)
                    wv.addJavascriptInterface(
                        ExtensionJsBridge(
                            context = container.context.applicationContext,
                            requiredToken = extBridgeToken,
                            runtimeContext = "tab",
                            onOpenTab = { url -> wv.post { latestOnOpenUrlInNewTab(url) } },
                            onSendMessageToTab = { extId, msgJson ->
                                wv.post {
                                    val extQ = JSONObject.quote(extId)
                                    val msgQ = JSONObject.quote(msgJson)
                                    wv.evaluateJavascript(
                                        "window.__aaExtDispatchMessage && window.__aaExtDispatchMessage($extQ, $msgQ);",
                                        null
                                    )
                                }
                            },
                            activeTabProvider = { latestTab.url to latestTab.title }
                        ),
                        "AABrowseExtBridge"
                    )

                    wv.setFindListener { activeOrdinal, numberOfMatches, isDoneCounting ->
                        if (isDoneCounting) {
                            onFindMatchesUpdated(activeOrdinal, numberOfMatches)
                        }
                    }

                    wv.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                        val lowerUrl = url.lowercase()
                        if (lowerUrl.endsWith(".crx") ||
                            mimeType.equals("application/x-chrome-extension", ignoreCase = true) ||
                            lowerUrl.contains("clients2.google.com/service/update2/crx")
                        ) {
                            onInstallCrxUrl(url)
                        } else {
                            onDownloadRequested(url, userAgent, contentDisposition, mimeType)
                        }
                    }

                    wv.setOnLongClickListener { view ->
                        val hit = (view as WebView).hitTestResult
                        when (hit.type) {
                            WebView.HitTestResult.SRC_ANCHOR_TYPE,
                            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                                val extra = hit.extra
                                if (!extra.isNullOrBlank()) {
                                    onLongPressLink(LinkContextAction(extra, isImage = false))
                                    true
                                } else false
                            }
                            WebView.HitTestResult.IMAGE_TYPE -> {
                                val extra = hit.extra
                                if (!extra.isNullOrBlank()) {
                                    onLongPressLink(LinkContextAction(extra, isImage = true))
                                    true
                                } else false
                            }
                            else -> false
                        }
                    }

                    wv.webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val reqUrl = request?.url?.toString() ?: return null

                            // Serve virtual extension asset URLs (chrome.runtime.getURL & chrome-extension://)
                            latestExtensions.firstOrNull { ext ->
                                ext.enabled && (
                                    request.url?.host.equals(
                                        ChromeExtensionEngine.extensionVirtualHost(ext.id),
                                        ignoreCase = true
                                    ) || (
                                        request.url?.scheme.equals("chrome-extension", ignoreCase = true) &&
                                            request.url?.host.equals(ext.id, ignoreCase = true)
                                        )
                                    )
                            }?.let { ext ->
                                return ChromeExtensionEngine.interceptExtensionAssetRequest(
                                    ext = ext,
                                    requestUrl = reqUrl,
                                    bridgeToken = pool.getExtensionBridgeToken(tab.id),
                                    runtimeContext = "tab"
                                )
                            }

                            val currentSettings = latestSettings
                            val inLoopCompat = pool.isLoopCompatMode(tab.id, reqUrl)
                            val useOkHttpDohFallback = !DohTunnelProxy.isProxyOverrideActive() && !inLoopCompat
                            if (request.isForMainFrame) {
                                if (useOkHttpDohFallback &&
                                    !isCloudflareVerificationUrl(reqUrl) &&
                                    DohHttpTransport.shouldInterceptWithDoh(
                                        dnsProvider = currentSettings.dnsProvider,
                                        host = request.url?.host,
                                        method = request.method,
                                        requestHeaders = request.requestHeaders
                                    )
                                ) {
                                    DohHttpTransport.fetchForWebView(
                                        url = reqUrl,
                                        method = request.method ?: "GET",
                                        requestHeaders = request.requestHeaders,
                                        dnsProvider = currentSettings.dnsProvider,
                                        customDnsUrl = currentSettings.customDnsUrl
                                    )?.let { return it }
                                }
                                return null
                            }

                            val isCfSub = isCloudflareVerificationUrl(reqUrl)
                            val pageHost = runCatching {
                                Uri.parse(latestTab.url).host?.lowercase()?.removePrefix("www.")
                            }.getOrNull()
                            val siteOverride = pageHost?.let { host ->
                                latestSiteSettings.firstOrNull { it.host.equals(host, ignoreCase = true) }
                            }
                            val allowlisted = currentSettings.allowlistedHosts +
                                if (siteOverride?.allowAds == true) setOf(pageHost) else emptySet()

                            if (!isCfSub) {
                                val blockReason = adBlockEngine.shouldBlock(
                                    requestUrl = reqUrl,
                                    pageHost = pageHost,
                                    adBlockEnabled = currentSettings.adBlockEnabled,
                                    allowlistedHosts = allowlisted,
                                    customRules = latestCustomRules,
                                    extraBlockedPatterns = latestExtDnrPatterns,
                                    extraDnrRules = latestExtDnrRules
                                )
                                if (blockReason != null) {
                                    val reqHost = request.url?.host ?: reqUrl
                                    wv.post {
                                        onRequestBlocked(
                                            tab.id,
                                            BlockedRequestLog(
                                                host = reqHost,
                                                url = reqUrl,
                                                reason = blockReason
                                            )
                                        )
                                    }
                                    val originHeader = request.requestHeaders?.entries
                                        ?.firstOrNull { it.key.equals("Origin", ignoreCase = true) }
                                        ?.value
                                    return adBlockEngine.createEmptyResponse(reqUrl, originHeader)
                                }

                                if (currentSettings.captureMediaEnabled) {
                                    val normalizedUrl = normalizeCapturedResourceUrl(reqUrl)
                                    if (seenCapturedUrls.size < 160 && seenCapturedUrls.add(normalizedUrl)) {
                                        val category = classifyResourceUrl(normalizedUrl)
                                        wv.post {
                                            onResourceCaptured(
                                                tab.id,
                                                CapturedResource(url = normalizedUrl, category = category)
                                            )
                                        }
                                    }
                                }
                            }

                            if (!DohTunnelProxy.isProxyOverrideActive() &&
                                DohHttpTransport.shouldInterceptWithDoh(
                                    dnsProvider = currentSettings.dnsProvider,
                                    host = request.url?.host,
                                    method = request.method,
                                    requestHeaders = request.requestHeaders
                                )
                            ) {
                                DohHttpTransport.fetchForWebView(
                                    url = reqUrl,
                                    method = request.method ?: "GET",
                                    requestHeaders = request.requestHeaders,
                                    dnsProvider = currentSettings.dnsProvider,
                                    customDnsUrl = currentSettings.customDnsUrl
                                )?.let { return it }
                            }
                            return super.shouldInterceptRequest(view, request)
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val target = request?.url ?: return false
                            val scheme = target.scheme?.lowercase() ?: return false
                            val targetStr = target.toString()
                            val currentPageUrl = view?.url ?: latestTab.url
                            val isBypassed = if (request.isForMainFrame) {
                                pool.consumeDirectLoadUrl(tab.id, targetStr)
                            } else {
                                false
                            }

                            if (WebSecurityPolicy.shouldBlockSchemeNavigation(
                                    targetUrl = targetStr,
                                    currentPageUrl = currentPageUrl,
                                    isAppInitiatedLoad = isBypassed
                                )
                            ) {
                                return true
                            }

                            if (request.isForMainFrame) {
                                val compatBypass = pool.isLoopCompatMode(tab.id, targetStr)
                                if (scheme == "http") {
                                    val wasJustAutoUpgraded = pool.wasRecentlyAutoUpgradedHost(tab.id, targetStr)
                                    if (wasJustAutoUpgraded || request.isRedirect) {
                                        if (wasJustAutoUpgraded) {
                                            WebSecurityPolicy.allowHttpFallbackForUrl(targetStr)
                                        }
                                    } else if (latestSettings.httpsFirstEnabled && !isBypassed && !compatBypass) {
                                        val upgraded = WebSecurityPolicy.computeHttpsUpgradeUrl(
                                            rawUrl = targetStr,
                                            httpsFirstEnabled = true,
                                            httpFallbackHosts = WebSecurityPolicy.getHttpFallbackHostsSnapshot()
                                        )
                                        if (upgraded != null) {
                                            pool.markDirectLoadUrl(tab.id, upgraded)
                                            pool.markAutoHttpsUpgrade(tab.id, upgraded)
                                            pool.markActiveNavigationUrl(tab.id, upgraded)
                                            view?.loadUrl(upgraded)
                                            return true
                                        }
                                    }
                                }

                                val evaluation = HiddenLinkGuard.evaluateHiddenNavigation(
                                    targetUrl = targetStr,
                                    currentPageUrl = currentPageUrl,
                                    isForMainFrame = request.isForMainFrame,
                                    isRedirect = request.isRedirect,
                                    hasGesture = request.hasGesture(),
                                    isBypassedDirectLoad = isBypassed,
                                    tapSnapshot = pool.getTapSnapshot(tab.id)
                                )
                                if (evaluation.intercept) {
                                    wv.post {
                                        latestOnHiddenLinkRequested(
                                            tab.id,
                                            evaluation.hiddenUrl,
                                            evaluation.mainUrl
                                        )
                                    }
                                    return true
                                }

                                if (!request.isRedirect && !compatBypass && !WebSecurityPolicy.isGoogleAuthUrl(targetStr)) {
                                    val targetHost = target.host?.lowercase()?.removePrefix("www.")
                                    val override = targetHost?.let { h ->
                                        latestSiteSettings.firstOrNull { it.host.equals(h, ignoreCase = true) }
                                    }
                                    val desktopActive = override?.desktopMode ?: latestTab.isDesktopMode
                                    if (desktopActive) {
                                        val rewritten = rewriteUrlForDesktopMode(targetStr, desktopMode = true)
                                        if (rewritten != targetStr && pool.allowDesktopRewrite(tab.id, rewritten)) {
                                            pool.markDirectLoadUrl(tab.id, rewritten)
                                            pool.markActiveNavigationUrl(tab.id, rewritten)
                                            view?.loadUrl(rewritten)
                                            return true
                                        }
                                    }
                                }

                                val targetHost = target.host?.lowercase()?.removePrefix("www.")
                                val targetSiteOverride = targetHost?.let { h ->
                                    latestSiteSettings.firstOrNull { it.host.equals(h, ignoreCase = true) }
                                }
                                pool.markActiveNavigationUrl(tab.id, targetStr)
                                applyWebSettingsIfChanged(
                                    pool = pool,
                                    tabId = tab.id,
                                    webView = wv,
                                    settings = latestSettings,
                                    siteOverride = targetSiteOverride,
                                    isIncognito = latestTab.isIncognito,
                                    isDesktopMode = latestTab.isDesktopMode,
                                    isDarkTheme = latestDark,
                                    currentUrl = targetStr
                                )
                            }
                            return false
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            val safeUrl = url ?: return
                            if (safeUrl == "about:blank" || safeUrl.startsWith("chrome-error://")) return
                            pool.markActiveNavigationUrl(tab.id, safeUrl)
                            val loopAction = pool.recordNavigationAndCheckLoop(tab.id, safeUrl)
                            if (loopAction == ReloadLoopAction.STOP_LOOP) {
                                view?.stopLoading()
                                wv.post { latestOnReloadLoopDetected(tab.id, safeUrl) }
                                return
                            }
                            val inLoopCompat = loopAction == ReloadLoopAction.ENABLE_COMPAT_BYPASS ||
                                pool.isLoopCompatMode(tab.id, safeUrl)

                            seenCapturedUrls.clear()
                            pool.clearTapSnapshot(tab.id)
                            appAudioManager?.setWebAudioDspActive(tab.id, false)
                            view?.keepScreenOn = false
                            onMediaPlayingChanged(tab.id, false)
                            val pageHost = runCatching {
                                Uri.parse(safeUrl).host?.lowercase()?.removePrefix("www.")
                            }.getOrNull()
                            val startSiteOverride = pageHost?.let { host ->
                                latestSiteSettings.firstOrNull { it.host.equals(host, ignoreCase = true) }
                            }
                            if (view != null) {
                                applyWebSettingsIfChanged(
                                    pool = pool,
                                    tabId = tab.id,
                                    webView = view,
                                    settings = latestSettings,
                                    siteOverride = startSiteOverride,
                                    isIncognito = latestTab.isIncognito,
                                    isDesktopMode = latestTab.isDesktopMode,
                                    isDarkTheme = latestDark,
                                    currentUrl = safeUrl
                                )
                            }
                            val isCloudflarePage = isCloudflareVerificationUrl(safeUrl)
                            val isGoogleAuthPage = WebSecurityPolicy.isGoogleAuthUrl(safeUrl)
                            if (!isCloudflarePage && !isGoogleAuthPage && !inLoopCompat) {
                                val token = pool.getExtensionBridgeToken(tab.id)
                                latestExtensions.filter { it.enabled }.forEach { ext ->
                                    val js = ChromeExtensionEngine.buildInjectionPayloadForPage(
                                        ext = ext,
                                        pageUrl = safeUrl,
                                        targetRunAt = "document_start",
                                        bridgeToken = token
                                    )
                                    if (!js.isNullOrBlank()) {
                                        view?.evaluateJavascript(js, null)
                                    }
                                }
                            }
                            onPageStarted(
                                tab.id,
                                safeUrl,
                                view?.canGoBack() == true,
                                view?.canGoForward() == true
                            )
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            val safeUrl = url ?: return
                            if (safeUrl == "about:blank" || safeUrl.startsWith("chrome-error://")) return
                            val inLoopCompat = pool.isLoopCompatMode(tab.id, safeUrl)
                            val pageTitle = view?.title.orEmpty()
                            val isCloudflarePage = isCloudflareVerificationUrl(safeUrl) ||
                                pageTitle.contains("Just a moment", ignoreCase = true) ||
                                pageTitle.contains("Attention Required", ignoreCase = true)
                            val isGoogleAuthPage = WebSecurityPolicy.isGoogleAuthUrl(safeUrl)
                            val currentSettings = latestSettings
                            val pageHost = runCatching {
                                Uri.parse(safeUrl).host?.lowercase()?.removePrefix("www.")
                            }.getOrNull()
                            val siteOverride = pageHost?.let { host ->
                                latestSiteSettings.firstOrNull { it.host.equals(host, ignoreCase = true) }
                            }
                            val isAllowlisted = (siteOverride?.allowAds == true) ||
                                (pageHost != null && currentSettings.allowlistedHosts.any {
                                    pageHost == it || pageHost.endsWith(".$it")
                                })

                            if (isCloudflarePage || isGoogleAuthPage || (pageHost != null && (pageHost == "google.com" || pageHost.endsWith(".google.com") || pageHost == "youtube.com" || pageHost.endsWith(".youtube.com")))) {
                                runCatching { CookieManager.getInstance().flush() }
                            }

                            if (!inLoopCompat &&
                                !isCloudflarePage &&
                                !isGoogleAuthPage &&
                                currentSettings.adBlockEnabled &&
                                currentSettings.cosmeticFilterEnabled &&
                                !isAllowlisted
                            ) {
                                val siteSelectors = if (pageHost != null) {
                                    latestCosmeticRules.filter { it.host == pageHost }.map { it.cssSelector }
                                } else emptyList()
                                view?.evaluateJavascript(
                                    adBlockEngine.buildCosmeticFilterScript(siteSelectors),
                                    null
                                )
                            }

                            if (!inLoopCompat &&
                                !isCloudflarePage &&
                                !isGoogleAuthPage &&
                                (siteOverride?.forceContextMenu == true || currentSettings.forceContextMenuEnabled)
                            ) {
                                view?.evaluateJavascript(FORCE_CONTEXT_MENU_JS, null)
                            }

                            if (!inLoopCompat && isGoogleAuthPage) {
                                view?.evaluateJavascript(LOGIN_WATCHER_JS, null)
                            } else if (!inLoopCompat && !isCloudflarePage) {
                                // Run matching enabled userscripts
                                latestUserscripts
                                    .filter { it.enabled && matchesUrlPattern(safeUrl, it.urlPattern) }
                                    .forEach { script ->
                                        view?.evaluateJavascript(script.scriptCode, null)
                                    }

                                // Run matching enabled Chrome extensions (document_end & document_idle)
                                val extToken = pool.getExtensionBridgeToken(tab.id)
                                latestExtensions.filter { it.enabled }.forEach { ext ->
                                    listOf("document_end", "document_idle").forEach { phase ->
                                        val js = ChromeExtensionEngine.buildInjectionPayloadForPage(
                                            ext = ext,
                                            pageUrl = safeUrl,
                                            targetRunAt = phase,
                                            bridgeToken = extToken
                                        )
                                        if (!js.isNullOrBlank()) {
                                            view?.evaluateJavascript(js, null)
                                        }
                                    }
                                }

                                // Scan DOM for media streams/links when captureMediaEnabled
                                if (currentSettings.captureMediaEnabled) {
                                    view?.evaluateJavascript(SCAN_DOM_MEDIA_JS) { jsonResult ->
                                        val discovered = parseDiscoveredMedia(jsonResult)
                                        if (discovered.isNotEmpty()) {
                                            onBulkMediaDiscovered(tab.id, discovered)
                                        }
                                    }
                                }

                                if (desktopActiveModeForUrl(safeUrl, latestTab, latestSiteSettings)) {
                                    view?.evaluateJavascript(DESKTOP_MODE_JS, null)
                                }
                                if (latestTab.isMuted) {
                                    view?.evaluateJavascript(buildMuteJs(true), null)
                                }
                                view?.evaluateJavascript(
                                    buildBackgroundPlayJs(
                                        enabled = currentSettings.backgroundPlayEnabled,
                                        inBackground = pool.isAppInBackground
                                    ),
                                    null
                                )
                                if (safeUrl.startsWith("http://", true) || safeUrl.startsWith("https://", true)) {
                                    view?.evaluateJavascript(HIDDEN_LINK_GUARD_JS, null)
                                    view?.evaluateJavascript(LOGIN_WATCHER_JS, null)
                                    view?.evaluateJavascript(MEDIA_PLAYBACK_WATCHER_JS, null)
                                    if (ChromeExtensionManager.isChromeWebStoreUrl(safeUrl)) {
                                        view?.evaluateJavascript(CHROME_WEB_STORE_HELPER_JS, null)
                                    }
                                    if (pageHost != null && (pageHost == "youtube.com" || pageHost.endsWith(".youtube.com") || pageHost == "youtu.be")) {
                                        view?.evaluateJavascript(YOUTUBE_COMPAT_JS, null)
                                    }
                                }
                                view?.evaluateJavascript(buildWebAudioDspJs(latestAudioEffectConfig), null)
                                view?.evaluateJavascript(BijoyUnicodeConverter.BIJOY_WEB_DOM_CONVERTER_JS, null)
                            }

                            pool.markVisitedHistoryUrl(tab.id, safeUrl)
                            onPageFinished(
                                tab.id,
                                safeUrl,
                                view?.title,
                                view?.canGoBack() == true,
                                view?.canGoForward() == true
                            )
                        }

                        override fun doUpdateVisitedHistory(
                            view: WebView?,
                            url: String?,
                            isReload: Boolean
                        ) {
                            super.doUpdateVisitedHistory(view, url, isReload)
                            val safeUrl = url ?: return
                            if (safeUrl == "about:blank" || safeUrl.startsWith("chrome-error://")) return
                            latestOnVisitedHistoryUpdated(
                                tab.id,
                                safeUrl,
                                view?.canGoBack() == true,
                                view?.canGoForward() == true
                            )
                            if (!isReload &&
                                !pool.isLoopCompatMode(tab.id, safeUrl) &&
                                !isCloudflareVerificationUrl(safeUrl) &&
                                !WebSecurityPolicy.isGoogleAuthUrl(safeUrl) &&
                                pool.shouldInjectForVisitedHistory(tab.id, safeUrl)
                            ) {
                                if (ChromeExtensionManager.isChromeWebStoreUrl(safeUrl)) {
                                    view?.evaluateJavascript(CHROME_WEB_STORE_HELPER_JS, null)
                                }
                                val extToken = pool.getExtensionBridgeToken(tab.id)
                                latestExtensions.filter { it.enabled }.forEach { ext ->
                                    listOf("document_end", "document_idle").forEach { phase ->
                                        val js = ChromeExtensionEngine.buildInjectionPayloadForPage(
                                            ext = ext,
                                            pageUrl = safeUrl,
                                            targetRunAt = phase,
                                            bridgeToken = extToken
                                        )
                                        if (!js.isNullOrBlank()) {
                                            view?.evaluateJavascript(js, null)
                                        }
                                    }
                                }
                            }
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            if (request?.isForMainFrame != true) return
                            val rawDesc = error?.description?.toString()?.trim().orEmpty()
                            val code = error?.errorCode ?: ERROR_UNKNOWN
                            if (rawDesc.equals("net::ERR_ABORTED", ignoreCase = true)) return
                            val failingUrl = request.url?.toString() ?: latestTab.url
                            val httpFallback = pool.consumeIfAutoHttpsUpgrade(tab.id, failingUrl)
                            val friendlyDesc = when {
                                rawDesc.isNotBlank() -> rawDesc
                                code == ERROR_TIMEOUT -> "net::ERR_TIMED_OUT"
                                code == ERROR_HOST_LOOKUP -> "net::ERR_NAME_NOT_RESOLVED"
                                code == ERROR_CONNECT -> "net::ERR_CONNECTION_FAILED"
                                code == ERROR_IO -> "net::ERR_CONNECTION_RESET"
                                code == ERROR_REDIRECT_LOOP -> "net::ERR_TOO_MANY_REDIRECTS"
                                else -> "net::ERR_FAILED ($code)"
                            }
                            wv.post {
                                latestOnPageLoadError(
                                    tab.id,
                                    WebLoadError(
                                        errorCode = code,
                                        description = friendlyDesc,
                                        failingUrl = failingUrl,
                                        httpFallbackUrl = httpFallback
                                    )
                                )
                            }
                        }

                        override fun onReceivedSslError(
                            view: WebView?,
                            handler: SslErrorHandler?,
                            error: SslError?
                        ) {
                            handler?.cancel()
                            val failingUrl = error?.url?.takeIf { it.isNotBlank() } ?: latestTab.url
                            val httpFallback = pool.consumeIfAutoHttpsUpgrade(tab.id, failingUrl)
                            val desc = WebSecurityPolicy.describeSslError(error?.primaryError)
                            wv.post {
                                latestOnPageLoadError(
                                    tab.id,
                                    WebLoadError(
                                        errorCode = ERROR_FAILED_SSL_HANDSHAKE,
                                        description = desc,
                                        failingUrl = failingUrl,
                                        isSecurityError = true,
                                        httpFallbackUrl = httpFallback
                                    )
                                )
                            }
                        }

                        @RequiresApi(Build.VERSION_CODES.O_MR1)
                        override fun onSafeBrowsingHit(
                            view: WebView?,
                            request: WebResourceRequest?,
                            threatType: Int,
                            callback: SafeBrowsingResponse?
                        ) {
                            callback?.backToSafety(true)
                            if (request?.isForMainFrame == false) return
                            val failingUrl = request?.url?.toString() ?: latestTab.url
                            val desc = WebSecurityPolicy.describeSafeBrowsingThreat(threatType)
                            wv.post {
                                latestOnPageLoadError(
                                    tab.id,
                                    WebLoadError(
                                        errorCode = ERROR_UNSAFE_RESOURCE,
                                        description = desc,
                                        failingUrl = failingUrl,
                                        isSecurityError = true
                                    )
                                )
                            }
                        }

                        @RequiresApi(Build.VERSION_CODES.O)
                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: RenderProcessGoneDetail?
                        ): Boolean {
                            if (view != null && pool.get(tab.id) !== view) {
                                safeDestroyWebView(view, rendererAlreadyGone = true)
                                return true
                            }
                            appAudioManager?.setWebAudioDspActive(tab.id, false)
                            pool.destroy(tab.id, rendererAlreadyGone = true)
                            wv.post {
                                onMediaPlayingChanged(tab.id, false)
                                onRenderProcessCrashed(tab.id)
                            }
                            return true
                        }
                    }

                    wv.webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            if (view?.url == "about:blank") return
                            onProgressChanged(tab.id, newProgress)
                            onNavigationChanged(
                                tab.id,
                                view?.canGoBack() == true,
                                view?.canGoForward() == true
                            )
                        }

                        override fun onReceivedTitle(view: WebView?, title: String?) {
                            if (!title.isNullOrBlank() && title != "about:blank") {
                                onReceivedTitle(tab.id, title)
                            }
                        }

                        override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
                            onReceivedIcon(tab.id, icon)
                        }

                        override fun onGeolocationPermissionsShowPrompt(
                            origin: String?,
                            callback: GeolocationPermissions.Callback?
                        ) {
                            callback?.invoke(origin, false, false)
                        }

                        override fun onPermissionRequest(request: PermissionRequest?) {
                            if (request == null) return
                            val originScheme = request.origin?.scheme?.lowercase()
                            val safeResources = request.resources.filter { res ->
                                res == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID && originScheme == "https"
                            }.toTypedArray()
                            if (safeResources.isNotEmpty()) {
                                request.grant(safeResources)
                            } else {
                                request.deny()
                            }
                        }

                        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                            if (view != null && callback != null) {
                                view.keepScreenOn = true
                                onShowFullscreenView(view, callback)
                            }
                        }

                        override fun onHideCustomView() {
                            onHideFullscreenView()
                        }

                        override fun onCreateWindow(
                            view: WebView?,
                            isDialog: Boolean,
                            isUserGesture: Boolean,
                            resultMsg: Message?
                        ): Boolean {
                            val parentView = view ?: return false
                            val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                            val tapSnapshot = pool.getTapSnapshot(tab.id)
                            val now = System.currentTimeMillis()
                            val recentTap = tapSnapshot?.takeIf {
                                (now - it.capturedAtMs) in 0L..HiddenLinkGuard.TAP_MATCH_WINDOW_MS
                            }

                            val tempWebView = WebView(parentView.context).apply {
                                this.settings.javaScriptEnabled = false
                            }
                            var handled = false
                            val cleanupRunnable = Runnable {
                                if (!handled) {
                                    handled = true
                                    safeDestroyWebView(tempWebView)
                                }
                            }
                            parentView.postDelayed(cleanupRunnable, 3000L)

                            tempWebView.webViewClient = object : WebViewClient() {
                                private fun interceptPopup(rawUrl: String?, fromOverrideLoading: Boolean): Boolean {
                                    if (handled) return true
                                    val popupUrl = rawUrl?.trim() ?: return false
                                    if (popupUrl == "about:blank" || popupUrl.isEmpty()) return false
                                    handled = true
                                    parentView.removeCallbacks(cleanupRunnable)

                                    val isTrustedAuth = recentTap?.isTrap != true &&
                                        WebSecurityPolicy.isTrustedAuthUrl(popupUrl)
                                    if (isTrustedAuth) {
                                        val session = AuthPopupSession(
                                            webView = tempWebView,
                                            initialUrl = popupUrl
                                        )
                                        configureOAuthPopupWebView(
                                            popupWebView = tempWebView,
                                            session = session,
                                            settings = latestSettings,
                                            onClose = {
                                                if (activeAuthPopup === session) {
                                                    activeAuthPopup = null
                                                }
                                            }
                                        )
                                        activeAuthPopup = session
                                        if (!fromOverrideLoading) {
                                            tempWebView.loadUrl(popupUrl)
                                            return true
                                        }
                                        return false
                                    }

                                    safeDestroyWebView(tempWebView)
                                    if (HiddenLinkGuard.isHttpOrHttps(popupUrl)) {
                                        val tappedMain = recentTap?.mainUrl?.takeIf {
                                            HiddenLinkGuard.isHttpOrHttps(it)
                                        }
                                        val matchesVisibleAnchor = recentTap != null &&
                                            !recentTap.isTrap &&
                                            tappedMain != null &&
                                            HiddenLinkGuard.urlsLooselyMatch(popupUrl, tappedMain)
                                        if (matchesVisibleAnchor || isCloudflareVerificationUrl(popupUrl)) {
                                            latestOnOpenUrlInNewTab(popupUrl)
                                        } else {
                                            latestOnHiddenLinkRequested(
                                                tab.id,
                                                popupUrl,
                                                if (recentTap?.isTrap == true) null else tappedMain
                                            )
                                        }
                                    }
                                    return true
                                }

                                override fun shouldOverrideUrlLoading(
                                    v: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean = interceptPopup(request?.url?.toString(), fromOverrideLoading = true)

                                override fun onPageStarted(v: WebView?, url: String?, favicon: Bitmap?) {
                                    interceptPopup(url, fromOverrideLoading = false)
                                }

                                @RequiresApi(Build.VERSION_CODES.O)
                                override fun onRenderProcessGone(
                                    v: WebView?,
                                    detail: RenderProcessGoneDetail?
                                ): Boolean {
                                    handled = true
                                    parentView.removeCallbacks(cleanupRunnable)
                                    safeDestroyWebView(v ?: tempWebView, rendererAlreadyGone = true)
                                    return true
                                }
                            }
                            transport.webView = tempWebView
                            resultMsg.sendToTarget()
                            return true
                        }
                    }
                }

                val liveUrl = webView.url?.takeIf { it.isNotBlank() && it != "about:blank" }
                    ?: pool.getActiveNavigationUrl(tab.id)
                    ?: tab.url
                val liveHost = HiddenLinkGuard.extractHost(liveUrl)
                val liveSiteOverride = liveHost?.let { host ->
                    latestSiteSettings.firstOrNull { it.host.equals(host, ignoreCase = true) }
                } ?: siteOverride

                applyWebSettingsIfChanged(
                    pool = pool,
                    tabId = tab.id,
                    webView = webView,
                    settings = latestSettings,
                    siteOverride = liveSiteOverride,
                    isIncognito = tab.isIncognito,
                    isDesktopMode = tab.isDesktopMode,
                    isDarkTheme = latestDark,
                    currentUrl = liveUrl
                )

                if (container.childCount != 1 || container.getChildAt(0) !== webView) {
                    (webView.parent as? ViewGroup)?.removeView(webView)
                    container.removeAllViews()
                    webView.layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    container.addView(webView)
                }
            }
        )

        val showIndicator = pullRefreshing || pullFraction > 0.04f
        val animatedScale by animateFloatAsState(
            targetValue = when {
                pullRefreshing -> 1f
                pullFraction > 0.04f -> (0.65f + 0.35f * pullFraction.coerceIn(0f, 1f))
                else -> 0f
            },
            animationSpec = tween(durationMillis = 150),
            label = "pull_refresh_scale"
        )
        val density = LocalDensity.current
        val indicatorOffsetPx = with(density) {
            if (pullRefreshing) {
                18.dp.toPx()
            } else {
                (-40).dp.toPx() + 92.dp.toPx() * pullFraction.coerceIn(0f, 1.2f)
            }
        }
        if (showIndicator || animatedScale > 0.05f) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 6.dp,
                tonalElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 4.dp)
                    .size(40.dp)
                    .graphicsLayer {
                        translationY = indicatorOffsetPx
                        scaleX = animatedScale
                        scaleY = animatedScale
                    }
                    .alpha(if (showIndicator) 1f else animatedScale)
                    .testTag("webview_pull_refresh_indicator")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (pullRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        val ready = pullFraction >= 1f
                        CircularProgressIndicator(
                            progress = { (pullFraction * 0.85f).coerceIn(0.05f, 0.88f) },
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.2.dp,
                            color = if (ready) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = if (ready) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier
                                .size(15.dp)
                                .graphicsLayer {
                                    rotationZ = pullFraction * 280f
                                }
                        )
                    }
                }
            }
        }

        activeAuthPopup?.let { popupSession ->
            OAuthPopupDialog(
                session = popupSession,
                onDismiss = { activeAuthPopup = null }
            )
        }
    }
}

@Composable
fun BackgroundWebViewParkHost(
    pool: WebViewPool,
    visibleTabId: String?,
    backgroundPlayEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val latestVisibleTabId by rememberUpdatedState(visibleTabId)
    val latestBgEnabled by rememberUpdatedState(backgroundPlayEnabled)
    AndroidView(
        modifier = modifier
            .size(1.dp)
            .alpha(0f),
        factory = { ctx -> FrameLayout(ctx) },
        update = { parkContainer ->
            pool.syncParkedViews(
                parkContainer = parkContainer,
                visibleTabId = latestVisibleTabId,
                backgroundPlay = latestBgEnabled
            )
        }
    )
}

@SuppressLint("SetJavaScriptEnabled")
private fun applyWebSettingsIfChanged(
    pool: WebViewPool,
    tabId: String,
    webView: WebView,
    settings: BrowserSettings,
    siteOverride: SiteSettingEntity?,
    isIncognito: Boolean,
    isDesktopMode: Boolean,
    isDarkTheme: Boolean,
    currentUrl: String = ""
) {
    val effectiveJs = siteOverride?.jsEnabled ?: settings.javaScriptEnabled
    val effectiveDesktop = siteOverride?.desktopMode ?: isDesktopMode
    val forceDark = isDarkTheme && settings.forceDarkWebContent
    val resolvedUrl = currentUrl.ifBlank { webView.url.orEmpty() }
    val isLocalDoc = WebSecurityPolicy.isLocalDocumentUrl(resolvedUrl)
    val isGoogleAuth = WebSecurityPolicy.isGoogleAuthUrl(resolvedUrl)
    val useRealChrome = WebSecurityPolicy.usesRealGoogleWebProfile(resolvedUrl)
    val desired = AppliedWebConfig(
        javaScriptEnabled = effectiveJs,
        isIncognito = isIncognito,
        isDesktopMode = effectiveDesktop,
        forceDarkWeb = forceDark,
        textZoom = settings.webTextZoom,
        safeBrowsingEnabled = settings.safeBrowsingEnabled,
        strictMixedContent = settings.strictMixedContent,
        blockThirdPartyCookies = settings.blockThirdPartyCookies,
        isLocalDoc = isLocalDoc,
        isGoogleAuthMode = isGoogleAuth,
        useRealChromeProfile = useRealChrome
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
    ws.allowFileAccess = desired.isLocalDoc
    ws.allowContentAccess = desired.isLocalDoc
    @Suppress("DEPRECATION")
    ws.allowFileAccessFromFileURLs = false
    @Suppress("DEPRECATION")
    ws.allowUniversalAccessFromFileURLs = false
    ws.setGeolocationEnabled(false)
    ws.mediaPlaybackRequiresUserGesture = false
    ws.setSupportMultipleWindows(true)
    ws.javaScriptCanOpenWindowsAutomatically = true
    ws.mixedContentMode = if (desired.strictMixedContent) {
        WebSettings.MIXED_CONTENT_NEVER_ALLOW
    } else {
        WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
    }
    ws.cacheMode = if (desired.isIncognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT

    if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
        runCatching {
            WebSettingsCompat.setSafeBrowsingEnabled(ws, desired.safeBrowsingEnabled)
        }
    }

    runCatching {
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(
            webView,
            !desired.blockThirdPartyCookies || desired.isGoogleAuthMode || desired.useRealChromeProfile
        )
    }

    suppressRequestedWithHeaderIfSupported(ws)

    if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION)) {
        runCatching {
            // Avoid failing passkey/Credential Manager assertions on external sites without assetlinks.json
            WebSettingsCompat.setWebAuthenticationSupport(
                ws,
                WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_NONE
            )
        }
    }

    enableBackForwardCacheIfSupported(ws)

    applyUserAgentAndHints(
        context = webView.context,
        ws = ws,
        isDesktopMode = desired.isDesktopMode,
        forceMobileAuthProfile = desired.isGoogleAuthMode,
        useRealChromeProfile = desired.useRealChromeProfile
    )

    if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
        runCatching {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(ws, desired.forceDarkWeb)
        }
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ws.isAlgorithmicDarkeningAllowed = desired.forceDarkWeb
    }

    pool.setAppliedConfig(tabId, desired)
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureOAuthPopupWebView(
    popupWebView: WebView,
    session: AuthPopupSession,
    settings: BrowserSettings,
    onClose: () -> Unit
) {
    val ws = popupWebView.settings
    ws.javaScriptEnabled = true
    ws.domStorageEnabled = true
    ws.databaseEnabled = true
    ws.builtInZoomControls = true
    ws.displayZoomControls = false
    ws.useWideViewPort = true
    ws.loadWithOverviewMode = true
    ws.setSupportZoom(true)
    ws.allowFileAccess = false
    ws.allowContentAccess = false
    @Suppress("DEPRECATION")
    ws.allowFileAccessFromFileURLs = false
    @Suppress("DEPRECATION")
    ws.allowUniversalAccessFromFileURLs = false
    ws.setGeolocationEnabled(false)
    ws.setSupportMultipleWindows(false)
    ws.javaScriptCanOpenWindowsAutomatically = true
    ws.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW

    if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
        runCatching {
            WebSettingsCompat.setSafeBrowsingEnabled(ws, settings.safeBrowsingEnabled)
        }
    }
    runCatching {
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(popupWebView, true)
    }
    suppressRequestedWithHeaderIfSupported(ws)
    if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION)) {
        runCatching {
            WebSettingsCompat.setWebAuthenticationSupport(
                ws,
                WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_NONE
            )
        }
    }
    applyUserAgentAndHints(
        context = popupWebView.context,
        ws = ws,
        isDesktopMode = false,
        forceMobileAuthProfile = WebSecurityPolicy.isGoogleAuthUrl(session.currentUrl),
        useRealChromeProfile = WebSecurityPolicy.usesRealGoogleWebProfile(session.currentUrl)
    )

    popupWebView.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val targetStr = request?.url?.toString() ?: return false
            if (WebSecurityPolicy.shouldBlockSchemeNavigation(
                    targetUrl = targetStr,
                    currentPageUrl = view?.url ?: session.currentUrl,
                    isAppInitiatedLoad = false
                )
            ) {
                return true
            }
            if (request.isForMainFrame) {
                session.currentUrl = targetStr
                applyUserAgentAndHints(
                    context = popupWebView.context,
                    ws = popupWebView.settings,
                    isDesktopMode = false,
                    forceMobileAuthProfile = WebSecurityPolicy.isGoogleAuthUrl(targetStr),
                    useRealChromeProfile = WebSecurityPolicy.usesRealGoogleWebProfile(targetStr)
                )
            }
            return false
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            val safeUrl = url ?: return
            if (safeUrl == "about:blank") return
            session.currentUrl = safeUrl
            session.canGoBack = view?.canGoBack() == true
            applyUserAgentAndHints(
                context = popupWebView.context,
                ws = popupWebView.settings,
                isDesktopMode = false,
                forceMobileAuthProfile = WebSecurityPolicy.isGoogleAuthUrl(safeUrl),
                useRealChromeProfile = WebSecurityPolicy.usesRealGoogleWebProfile(safeUrl)
            )
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            val safeUrl = url ?: return
            if (safeUrl == "about:blank") return
            session.currentUrl = safeUrl
            session.currentTitle = view?.title.orEmpty()
            session.canGoBack = view?.canGoBack() == true
            runCatching { CookieManager.getInstance().flush() }
        }

        override fun onReceivedSslError(
            view: WebView?,
            handler: SslErrorHandler?,
            error: SslError?
        ) {
            handler?.cancel()
        }

        @RequiresApi(Build.VERSION_CODES.O_MR1)
        override fun onSafeBrowsingHit(
            view: WebView?,
            request: WebResourceRequest?,
            threatType: Int,
            callback: SafeBrowsingResponse?
        ) {
            callback?.backToSafety(true)
        }

        @RequiresApi(Build.VERSION_CODES.O)
        override fun onRenderProcessGone(
            view: WebView?,
            detail: RenderProcessGoneDetail?
        ): Boolean {
            session.markRendererGone()
            mainTeardownHandler.post { onClose() }
            return true
        }
    }

    popupWebView.webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            session.progress = newProgress
            session.canGoBack = view?.canGoBack() == true
        }

        override fun onReceivedTitle(view: WebView?, title: String?) {
            if (!title.isNullOrBlank() && title != "about:blank") {
                session.currentTitle = title
            }
        }

        override fun onCloseWindow(window: WebView?) {
            runCatching { CookieManager.getInstance().flush() }
            mainTeardownHandler.post { onClose() }
        }
    }
}

private fun syncAuthProfileBeforeLoad(
    pool: WebViewPool,
    webView: WebView,
    tabId: String,
    targetUrl: String
) {
    pool.markActiveNavigationUrl(tabId, targetUrl)
    val prev = pool.getAppliedConfig(tabId) ?: return
    val isGoogleAuth = WebSecurityPolicy.isGoogleAuthUrl(targetUrl)
    val useRealChrome = WebSecurityPolicy.usesRealGoogleWebProfile(targetUrl)
    val isLocalDoc = WebSecurityPolicy.isLocalDocumentUrl(targetUrl)
    if (prev.isGoogleAuthMode == isGoogleAuth &&
        prev.useRealChromeProfile == useRealChrome &&
        prev.isLocalDoc == isLocalDoc
    ) return

    webView.settings.allowFileAccess = isLocalDoc
    webView.settings.allowContentAccess = isLocalDoc
    runCatching {
        CookieManager.getInstance().setAcceptThirdPartyCookies(
            webView,
            !prev.blockThirdPartyCookies || isGoogleAuth || useRealChrome
        )
    }
    applyUserAgentAndHints(
        context = webView.context,
        ws = webView.settings,
        isDesktopMode = prev.isDesktopMode,
        forceMobileAuthProfile = isGoogleAuth,
        useRealChromeProfile = useRealChrome
    )
    pool.setAppliedConfig(
        tabId,
        prev.copy(
            isGoogleAuthMode = isGoogleAuth,
            useRealChromeProfile = useRealChrome,
            isLocalDoc = isLocalDoc
        )
    )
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
    // Experimental BFCache pins full DOM/JS heaps in renderer memory and can trigger code -1 kills
    if (WebViewFeature.isFeatureSupported(WebViewFeature.BACK_FORWARD_CACHE)) {
        runCatching {
            WebSettingsCompat.setBackForwardCacheEnabled(ws, false)
        }
    }
}

internal data class EffectiveUserAgentSelection(
    val userAgents: BrowserUserAgents,
    val useDesktopUa: Boolean,
    val targetUserAgent: String
)

internal fun resolveEffectiveUserAgent(
    defaultUa: String,
    isDesktopMode: Boolean,
    forceMobileAuthProfile: Boolean,
    useRealChromeProfile: Boolean
): EffectiveUserAgentSelection {
    val uas = if (useRealChromeProfile || forceMobileAuthProfile) {
        buildGoogleAuthUserAgents(defaultUa)
    } else {
        buildBrowserUserAgents(defaultUa)
    }
    val useDesktopUa = isDesktopMode && !forceMobileAuthProfile
    val targetUa = if (useDesktopUa) uas.desktopUserAgent else uas.mobileUserAgent
    return EffectiveUserAgentSelection(
        userAgents = uas,
        useDesktopUa = useDesktopUa,
        targetUserAgent = targetUa
    )
}

private fun applyUserAgentAndHints(
    context: Context,
    ws: WebSettings,
    isDesktopMode: Boolean,
    forceMobileAuthProfile: Boolean = false,
    useRealChromeProfile: Boolean = false
) {
    val defaultUa = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull().orEmpty()
    val selection = resolveEffectiveUserAgent(
        defaultUa = defaultUa,
        isDesktopMode = isDesktopMode,
        forceMobileAuthProfile = forceMobileAuthProfile,
        useRealChromeProfile = useRealChromeProfile
    )
    val uas = selection.userAgents
    if (ws.userAgentString != selection.targetUserAgent) {
        ws.userAgentString = selection.targetUserAgent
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
            val meta = if (selection.useDesktopUa) {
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

private fun desktopActiveModeForUrl(
    url: String,
    tab: BrowserTab,
    siteSettings: List<SiteSettingEntity>
): Boolean {
    val host = runCatching { Uri.parse(url).host?.lowercase()?.removePrefix("www.") }.getOrNull()
    val override = host?.let { h -> siteSettings.firstOrNull { it.host.equals(h, ignoreCase = true) } }
    return override?.desktopMode ?: tab.isDesktopMode
}

fun executeWebViewCommand(
    cmd: WebViewCommand,
    pool: WebViewPool,
    context: Context,
    onSourceReady: (String, String) -> Unit,
    onReaderReady: (ReaderArticle) -> Unit,
    onTtsTextReady: (String, String) -> Unit,
    onArchiveSaved: (String, String?) -> Unit
) {
    when (cmd) {
        is WebViewCommand.LoadUrl -> pool.get(cmd.tabId)?.let {
            syncAuthProfileBeforeLoad(pool, it, cmd.tabId, cmd.url)
            if (!pool.consumeDuplicateInitialLoad(cmd.tabId, cmd.url)) {
                pool.resetReloadLoopGuard(cmd.tabId)
                pool.markDirectLoadUrl(cmd.tabId, cmd.url)
                pool.markActiveNavigationUrl(cmd.tabId, cmd.url)
                it.loadUrl(cmd.url)
            }
        }
        is WebViewCommand.LoadUrlBypassHiddenGuard -> pool.get(cmd.tabId)?.let {
            syncAuthProfileBeforeLoad(pool, it, cmd.tabId, cmd.url)
            if (!pool.consumeDuplicateInitialLoad(cmd.tabId, cmd.url)) {
                pool.resetReloadLoopGuard(cmd.tabId)
                pool.markDirectLoadUrl(cmd.tabId, cmd.url)
                pool.markActiveNavigationUrl(cmd.tabId, cmd.url)
                it.loadUrl(cmd.url)
            }
        }
        is WebViewCommand.GoBack -> pool.get(cmd.tabId)?.let {
            if (it.canGoBack()) {
                pool.resetReloadLoopGuard(cmd.tabId)
                it.goBack()
            }
        }
        is WebViewCommand.GoForward -> pool.get(cmd.tabId)?.let {
            if (it.canGoForward()) {
                pool.resetReloadLoopGuard(cmd.tabId)
                it.goForward()
            }
        }
        is WebViewCommand.Reload -> pool.get(cmd.tabId)?.let {
            pool.resetReloadLoopGuard(cmd.tabId)
            pool.clearDesktopRewriteCooldown(cmd.tabId)
            it.reload()
        }
        is WebViewCommand.StopLoading -> pool.get(cmd.tabId)?.stopLoading()
        is WebViewCommand.DestroyTab -> pool.destroy(cmd.tabId)
        is WebViewCommand.FindInPage -> pool.get(cmd.tabId)?.findAllAsync(cmd.query)
        is WebViewCommand.FindNext -> pool.get(cmd.tabId)?.findNext(cmd.forward)
        is WebViewCommand.ClearFind -> pool.get(cmd.tabId)?.clearMatches()
        is WebViewCommand.ClearAllWebData -> pool.clearAllCaches()
        is WebViewCommand.ExtractPageSource -> {
            pool.get(cmd.tabId)?.evaluateJavascript("document.documentElement.outerHTML") { raw ->
                val unescaped = decodeJsString(raw)
                onSourceReady(cmd.tabId, unescaped)
            }
        }
        is WebViewCommand.ExtractReaderMode -> {
            pool.get(cmd.tabId)?.let { wv ->
                val pageUrl = wv.url ?: ""
                wv.evaluateJavascript(READER_EXTRACTION_JS) { raw ->
                    val jsonStr = decodeJsString(raw)
                    val article = parseReaderJson(jsonStr, pageUrl)
                    onReaderReady(article)
                }
            }
        }
        is WebViewCommand.ExtractTextForTts -> {
            pool.get(cmd.tabId)?.let { wv ->
                val title = wv.title ?: "Webpage"
                wv.evaluateJavascript("(document.body ? document.body.innerText : '')") { raw ->
                    onTtsTextReady(title, decodeJsString(raw))
                }
            }
        }
        is WebViewCommand.SaveWebArchive -> {
            pool.get(cmd.tabId)?.saveWebArchive(cmd.targetPath, false) { savedPath ->
                onArchiveSaved(cmd.tabId, savedPath)
            }
        }
        is WebViewCommand.PrintPage -> {
            pool.get(cmd.tabId)?.let { wv ->
                val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                val adapter = wv.createPrintDocumentAdapter(cmd.jobName)
                pm?.print(cmd.jobName, adapter, PrintAttributes.Builder().build())
            }
        }
        is WebViewCommand.ForceVideoFullscreen -> {
            pool.get(cmd.tabId)?.evaluateJavascript(FORCE_VIDEO_FULLSCREEN_JS, null)
        }
        is WebViewCommand.ToggleElementPicker -> {
            val js = if (cmd.active) ENABLE_ELEMENT_PICKER_JS else DISABLE_ELEMENT_PICKER_JS
            pool.get(cmd.tabId)?.evaluateJavascript(js, null)
        }
        is WebViewCommand.SetTabMuted -> {
            pool.get(cmd.tabId)?.evaluateJavascript(buildMuteJs(cmd.muted), null)
        }
        is WebViewCommand.SetBackgroundPlay -> {
            pool.applyBackgroundPlayToAll(cmd.activeTabId, cmd.enabled)
        }
        is WebViewCommand.AutofillLogin -> {
            val userEsc = JSONObject.quote(cmd.username)
            val passEsc = JSONObject.quote(cmd.password)
            val js = """
                (function() {
                    var u = $userEsc, p = $passEsc;
                    var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
                    function fillEl(el, val) {
                        if (!el) return;
                        el.focus();
                        if (setter && setter.set) setter.set.call(el, val);
                        else el.value = val;
                        el.dispatchEvent(new Event('input', { bubbles: true }));
                        el.dispatchEvent(new Event('change', { bubbles: true }));
                    }
                    var passEl = document.querySelector('input[type="password"]:not([disabled])');
                    var scope = (passEl && passEl.form) ? passEl.form : document;
                    var userEl = scope.querySelector('input[type="email"]:not([disabled]), input[autocomplete*="username" i]:not([disabled]), input[name*="user" i]:not([disabled]), input[name*="email" i]:not([disabled]), input[name*="login" i]:not([disabled]), input[type="tel"]:not([disabled]), input[type="text"]:not([disabled])');
                    fillEl(userEl, u);
                    fillEl(passEl, p);
                })();
            """.trimIndent()
            pool.get(cmd.tabId)?.evaluateJavascript(js, null)
        }
        is WebViewCommand.DispatchExtensionMessage -> {
            val extIdEsc = JSONObject.quote(cmd.extId)
            val msgEsc = JSONObject.quote(cmd.messageJson)
            pool.get(cmd.tabId)?.evaluateJavascript(
                "window.__aaExtDispatchMessage && window.__aaExtDispatchMessage($extIdEsc, $msgEsc);",
                null
            )
        }
        is WebViewCommand.EvaluateExtensionJs -> {
            pool.get(cmd.tabId)?.evaluateJavascript(cmd.jsCode, null)
        }
        is WebViewCommand.ApplyDesktopModeAndReload -> {
            pool.get(cmd.tabId)?.let { wv ->
                val effectiveUrl = cmd.targetUrl.ifBlank { wv.url.orEmpty() }
                val prevConfig = pool.getAppliedConfig(cmd.tabId)
                val desktopChanged = prevConfig != null && prevConfig.isDesktopMode != cmd.desktopMode
                if (!desktopChanged &&
                    cmd.targetUrl.isNotBlank() &&
                    pool.consumeDuplicateInitialLoad(
                        tabId = cmd.tabId,
                        url = cmd.targetUrl,
                        expectedDesktopMode = cmd.desktopMode
                    )
                ) {
                    return@let
                }

                pool.resetReloadLoopGuard(cmd.tabId)
                if (desktopChanged) {
                    pool.clearDesktopRewriteCooldown(cmd.tabId)
                }

                val isGoogleAuth = WebSecurityPolicy.isGoogleAuthUrl(effectiveUrl)
                val useRealChrome = WebSecurityPolicy.usesRealGoogleWebProfile(effectiveUrl)
                applyUserAgentAndHints(
                    context = wv.context,
                    ws = wv.settings,
                    isDesktopMode = cmd.desktopMode,
                    forceMobileAuthProfile = isGoogleAuth,
                    useRealChromeProfile = useRealChrome
                )
                prevConfig?.let { prev ->
                    pool.setAppliedConfig(
                        cmd.tabId,
                        prev.copy(
                            isDesktopMode = cmd.desktopMode,
                            isGoogleAuthMode = isGoogleAuth,
                            useRealChromeProfile = useRealChrome
                        )
                    )
                }
                val currentUrl = wv.url.orEmpty()
                if (cmd.targetUrl.isNotBlank() &&
                    cmd.targetUrl != HOME_URL &&
                    (cmd.targetUrl != currentUrl || currentUrl.startsWith("chrome-error://"))
                ) {
                    pool.markDirectLoadUrl(cmd.tabId, cmd.targetUrl)
                    pool.markActiveNavigationUrl(cmd.tabId, cmd.targetUrl)
                    wv.loadUrl(cmd.targetUrl)
                } else {
                    wv.reload()
                }
            }
        }
    }
}

internal data class BrowserUserAgents(
    val chromeVersion: String,
    val chromeMajorVersion: String,
    val desktopUserAgent: String,
    val mobileUserAgent: String
)

internal fun buildBrowserUserAgents(defaultUa: String): BrowserUserAgents {
    val versionMatch = Regex("""Chrome/(\d+(?:\.\d+)*)""").find(defaultUa)
    val chromeVersion = versionMatch?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() } ?: "133.0.0.0"
    val major = chromeVersion.substringBefore('.').takeIf { it.isNotBlank() } ?: "133"
    val desktopUa =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVersion Safari/537.36"
    val rawCleanedMobile = defaultUa
        .replace(Regex("""\s*;\s*wv\b"""), "")
        .replace(Regex("""Version/\S+\s+"""), "")
        .replace(Regex("""\s{2,}"""), " ")
        .trim()
    val cleanedMobile = when {
        rawCleanedMobile.isBlank() ->
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVersion Mobile Safari/537.36"
        Regex("""Chrome/\d+(?:\.\d+)*""").containsMatchIn(rawCleanedMobile) ->
            rawCleanedMobile
        else -> "$rawCleanedMobile Chrome/$chromeVersion"
    }
    return BrowserUserAgents(
        chromeVersion = chromeVersion,
        chromeMajorVersion = major,
        desktopUserAgent = desktopUa,
        mobileUserAgent = cleanedMobile
    )
}

internal fun buildGoogleAuthUserAgents(defaultUa: String): BrowserUserAgents {
    val versionMatch = Regex("""Chrome/(\d+(?:\.\d+)*)""").find(defaultUa)
    val chromeVersion = versionMatch?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() } ?: "133.0.0.0"
    val major = chromeVersion.substringBefore('.').takeIf { it.isNotBlank() } ?: "133"
    val rawCleanedMobile = defaultUa
        .replace(Regex("""\s*;\s*wv\b"""), "")
        .replace(Regex("""Version/\S+\s+"""), "")
        .replace(Regex("""\s{2,}"""), " ")
        .trim()
    val cleanedMobile = when {
        rawCleanedMobile.isBlank() ->
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVersion Mobile Safari/537.36"
        Regex("""Chrome/\d+(?:\.\d+)*""").containsMatchIn(rawCleanedMobile) -> rawCleanedMobile
        else -> "$rawCleanedMobile Chrome/$chromeVersion"
    }
    val desktopUa =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVersion Safari/537.36"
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

private val CHROME_WEB_STORE_HELPER_JS = """
    (function() {
        try {
            if (!/chromewebstore\.google\.com|chrome\.google\.com/i.test(location.hostname)) return;
            if (window.__aaCwsHelperHooked) return;
            window.__aaCwsHelperHooked = true;
            document.addEventListener('click', function(e) {
                try {
                    if (!/\/detail\//i.test(location.pathname)) return;
                    var btn = e.target && e.target.closest ? e.target.closest('button, [role="button"]') : null;
                    if (!btn) return;
                    var label = ((btn.innerText || btn.textContent || '') + ' ' + (btn.getAttribute('aria-label') || '')).toLowerCase();
                    if (label.indexOf('add to chrome') !== -1 || label.indexOf('use in chrome') !== -1 || label.indexOf('install') !== -1) {
                        e.preventDefault();
                        e.stopPropagation();
                        if (window.AABrowseBridge && window.AABrowseBridge.onChromeWebStoreInstallRequested) {
                            window.AABrowseBridge.onChromeWebStoreInstallRequested();
                        }
                    }
                } catch (_) {}
            }, true);
        } catch (_) {}
    })();
""".trimIndent()

private val DESKTOP_MODE_JS = """
    (function() {
        try {
            if (location.hostname === 'challenges.cloudflare.com' ||
                location.pathname.indexOf('/cdn-cgi/') === 0 ||
                location.search.indexOf('__cf_chl_') !== -1 ||
                !!window._cf_chl_opt ||
                !!document.getElementById('challenge-form') ||
                !!document.getElementById('cf-turnstile') ||
                !!document.getElementById('challenge-stage') ||
                !!document.querySelector('script[src*="challenges.cloudflare.com"], iframe[src*="challenges.cloudflare.com"]') ||
                (document.title && (document.title.indexOf('Just a moment') !== -1 || document.title.indexOf('Attention Required') !== -1))
            ) {
                return;
            }
            window.__aaDesktopMode = true;
            function applyDesktopViewport() {
                if (!window.__aaDesktopMode) return;
                var head = document.head || document.documentElement;
                if (!head) return;
                var metas = document.querySelectorAll('meta[name="viewport" i]');
                if (metas.length === 0) {
                    var m = document.createElement('meta');
                    m.name = 'viewport';
                    m.content = 'width=1280';
                    head.appendChild(m);
                } else {
                    for (var i = 0; i < metas.length; i++) {
                        var cur = metas[i].getAttribute('content') || '';
                        if (cur.indexOf('width=1280') === -1) {
                            metas[i].setAttribute('content', 'width=1280');
                        }
                    }
                }
            }
            applyDesktopViewport();
            if (!window.__aaDesktopViewportHooked) {
                window.__aaDesktopViewportHooked = true;
                document.addEventListener('DOMContentLoaded', applyDesktopViewport, true);
                var target = document.head || document.documentElement;
                if (window.MutationObserver && target) {
                    var mo = new MutationObserver(function() {
                        if (window.__aaDesktopMode) applyDesktopViewport();
                    });
                    mo.observe(target, { childList: true, attributes: true, attributeFilter: ['content'] });
                }
            }
        } catch (_) {}
    })();
""".trimIndent()

private fun matchesUrlPattern(url: String, pattern: String): Boolean {
    val clean = pattern.trim()
    if (clean.isEmpty() || clean == "*") return true
    val regexStr = clean.split("*").joinToString(".*") { Regex.escape(it) }
    return runCatching { Regex(regexStr, RegexOption.IGNORE_CASE).containsMatchIn(url) }.getOrDefault(false)
}

private fun decodeJsString(raw: String?): String {
    if (raw.isNullOrBlank() || raw == "null") return ""
    return runCatching { JSONObject("{\"v\":$raw}").getString("v") }.getOrDefault(raw.trim('"'))
}

private fun parseReaderJson(jsonStr: String, fallbackUrl: String): ReaderArticle {
    return runCatching {
        val obj = JSONObject(jsonStr)
        val arr = obj.optJSONArray("paragraphs") ?: JSONArray()
        val list = buildList {
            for (i in 0 until arr.length()) {
                val p = arr.optString(i).trim()
                if (p.isNotEmpty()) add(p)
            }
        }
        ReaderArticle(
            title = obj.optString("title").ifBlank { fallbackUrl },
            byline = obj.optString("byline"),
            url = fallbackUrl,
            paragraphs = list
        )
    }.getOrElse {
        ReaderArticle(title = fallbackUrl, byline = "", url = fallbackUrl, paragraphs = emptyList())
    }
}

private fun parseDiscoveredMedia(raw: String?): List<CapturedResource> {
    val jsonStr = decodeJsString(raw)
    if (jsonStr.isBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(jsonStr)
        buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val url = item.optString("url")
                val type = item.optString("type")
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    val cat = if (type == "media") ResourceCategory.MEDIA else classifyResourceUrl(url)
                    add(CapturedResource(url = url, category = cat, mimeHint = type))
                }
            }
        }
    }.getOrDefault(emptyList())
}

private val FORCE_CONTEXT_MENU_JS = """
    (function() {
        var s = document.getElementById('aa-force-ctx') || document.createElement('style');
        s.id = 'aa-force-ctx';
        s.textContent = '* { -webkit-user-select: text !important; user-select: text !important; -webkit-touch-callout: default !important; }';
        (document.head || document.documentElement).appendChild(s);
        window.oncontextmenu = null;
        document.oncontextmenu = null;
        document.addEventListener('contextmenu', function(e) { e.stopPropagation(); }, true);
    })();
""".trimIndent()

private val SCAN_DOM_MEDIA_JS = """
    (function() {
        var out = [];
        document.querySelectorAll('video, audio, source').forEach(function(el) {
            var src = el.currentSrc || el.src;
            if (src && src.indexOf('http') === 0) out.push({ url: src, type: 'media' });
        });
        document.querySelectorAll('a[href]').forEach(function(a) {
            var href = a.href || '';
            if (/\.(mp4|m3u8|mp3|webm|pdf|zip|apk|png|jpg|jpeg)(\?|$)/i.test(href)) {
                out.push({ url: href, type: 'link' });
            }
        });
        return JSON.stringify(out.slice(0, 60));
    })();
""".trimIndent()

private val READER_EXTRACTION_JS = """
    (function() {
        var root = document.querySelector('article') || document.querySelector('main') || document.body;
        var title = (document.querySelector('h1') && document.querySelector('h1').innerText) || document.title || '';
        var authorEl = document.querySelector('[rel="author"], .author, .byline');
        var byline = authorEl ? authorEl.innerText.trim() : '';
        var blocks = root ? root.querySelectorAll('p, h2, h3, li, blockquote') : [];
        var paras = [];
        for (var i = 0; i < blocks.length; i++) {
            var txt = (blocks[i].innerText || '').trim();
            if (txt.length > 25) paras.push(txt);
        }
        return JSON.stringify({ title: title, byline: byline, paragraphs: paras.slice(0, 120) });
    })();
""".trimIndent()

private val FORCE_VIDEO_FULLSCREEN_JS = """
    (function() {
        var v = document.querySelector('video');
        if (v) {
            if (v.requestFullscreen) v.requestFullscreen();
            else if (v.webkitEnterFullscreen) v.webkitEnterFullscreen();
            else {
                v.style.position = 'fixed';
                v.style.top = '0';
                v.style.left = '0';
                v.style.width = '100vw';
                v.style.height = '100vh';
                v.style.zIndex = '999999';
                v.style.background = '#000';
            }
            v.play && v.play();
        }
    })();
""".trimIndent()

private val ENABLE_ELEMENT_PICKER_JS = """
    (function() {
        if (window.__aaPickerActive) return;
        window.__aaPickerActive = true;
        function buildSelector(el) {
            if (el.id && /^[a-zA-Z0-9_-]+$/.test(el.id)) return '#' + el.id;
            var tag = el.tagName.toLowerCase();
            if (el.className && typeof el.className === 'string') {
                var cls = el.className.trim().split(/\s+/).filter(function(c) { return /^[a-zA-Z0-9_-]+$/.test(c); }).slice(0, 2);
                if (cls.length) return tag + '.' + cls.join('.');
            }
            return tag;
        }
        window.__aaPickerHandler = function(e) {
            if (!window.__aaPickerActive) return;
            e.preventDefault();
            e.stopPropagation();
            var el = e.target;
            if (!el || el === document.body || el === document.documentElement) return;
            var sel = buildSelector(el);
            el.style.display = 'none';
            window.__aaPickerActive = false;
            document.removeEventListener('click', window.__aaPickerHandler, true);
            if (window.AABrowseBridge) {
                window.AABrowseBridge.onElementSelected(location.hostname, sel);
            }
        };
        document.addEventListener('click', window.__aaPickerHandler, true);
    })();
""".trimIndent()

private val DISABLE_ELEMENT_PICKER_JS = """
    (function() {
        window.__aaPickerActive = false;
        if (window.__aaPickerHandler) {
            document.removeEventListener('click', window.__aaPickerHandler, true);
        }
    })();
""".trimIndent()

private fun buildMuteJs(muted: Boolean): String = """
    (function() {
        var m = $muted;
        window.__aaTabMuted = m;
        document.querySelectorAll('video, audio').forEach(function(el) {
            el.muted = m;
        });
        if (m && !window.__aaMuteHooked) {
            window.__aaMuteHooked = true;
            document.addEventListener('play', function(e) {
                if (window.__aaTabMuted && e.target && (e.target.tagName === 'VIDEO' || e.target.tagName === 'AUDIO')) {
                    e.target.muted = true;
                }
            }, true);
        }
    })();
""".trimIndent()

private fun buildBackgroundPlayJs(enabled: Boolean, inBackground: Boolean = false): String = """
    (function() {
        window.__aaBgPlay = $enabled;
        window.__aaInBg = $inBackground;
        window.__aaFindMediaElements = window.__aaFindMediaElements || function() {
            var found = [];
            var seenDocs = [];
            function walkRoot(root) {
                if (!root || seenDocs.indexOf(root) !== -1) return;
                seenDocs.push(root);
                try {
                    var media = root.querySelectorAll('video, audio');
                    for (var i = 0; i < media.length; i++) {
                        if (found.indexOf(media[i]) === -1) found.push(media[i]);
                    }
                    var all = root.querySelectorAll('*');
                    for (var j = 0; j < all.length; j++) {
                        if (all[j].shadowRoot) walkRoot(all[j].shadowRoot);
                    }
                    var iframes = root.querySelectorAll('iframe');
                    for (var k = 0; k < iframes.length; k++) {
                        try {
                            var cd = iframes[k].contentDocument;
                            if (cd) walkRoot(cd);
                        } catch (_) {}
                    }
                } catch (_) {}
            }
            walkRoot(document);
            return found;
        };

        if (window.__aaBgPlay) {
            window.__aaFindMediaElements().forEach(function(el) {
                if (!el.paused && !el.ended) {
                    el.__aaWantPlay = true;
                }
            });
        }
        if (!window.__aaBgHooked) {
            window.__aaBgHooked = true;
            window.__aaLastUserTap = 0;
            window.__aaBgPaused = false;
            window.__aaAllowSystemPause = false;
            ['pointerdown', 'touchstart', 'keydown', 'click'].forEach(function(ev) {
                document.addEventListener(ev, function() {
                    window.__aaLastUserTap = Date.now();
                }, true);
            });
            try {
                var isCfPage = function() {
                    return location.hostname === 'challenges.cloudflare.com' ||
                        location.pathname.indexOf('/cdn-cgi/') === 0 ||
                        location.search.indexOf('__cf_chl_') !== -1 ||
                        !!window._cf_chl_opt ||
                        !!document.getElementById('challenge-form') ||
                        !!document.getElementById('cf-turnstile') ||
                        !!document.getElementById('challenge-stage') ||
                        !!document.querySelector('script[src*="challenges.cloudflare.com"], iframe[src*="challenges.cloudflare.com"]') ||
                        (document.title && (document.title.indexOf('Just a moment') !== -1 || document.title.indexOf('Attention Required') !== -1));
                };
                if (!isCfPage()) {
                    var origHidden = Object.getOwnPropertyDescriptor(Document.prototype, 'hidden');
                    var origVis = Object.getOwnPropertyDescriptor(Document.prototype, 'visibilityState');
                    var origHasFocus = Document.prototype.hasFocus;
                    Object.defineProperty(document, 'hidden', {
                        configurable: true,
                        get: function() {
                            if (window.__aaBgPlay && !isCfPage()) return false;
                            return origHidden && origHidden.get ? origHidden.get.call(document) : false;
                        }
                    });
                    Object.defineProperty(document, 'webkitHidden', {
                        configurable: true,
                        get: function() {
                            if (window.__aaBgPlay && !isCfPage()) return false;
                            return origHidden && origHidden.get ? origHidden.get.call(document) : false;
                        }
                    });
                    Object.defineProperty(document, 'visibilityState', {
                        configurable: true,
                        get: function() {
                            if (window.__aaBgPlay && !isCfPage()) return 'visible';
                            return origVis && origVis.get ? origVis.get.call(document) : 'visible';
                        }
                    });
                    Object.defineProperty(document, 'webkitVisibilityState', {
                        configurable: true,
                        get: function() {
                            if (window.__aaBgPlay && !isCfPage()) return 'visible';
                            return origVis && origVis.get ? origVis.get.call(document) : 'visible';
                        }
                    });
                    document.hasFocus = function() {
                        if (window.__aaBgPlay && !isCfPage()) return true;
                        return origHasFocus ? origHasFocus.call(document) : true;
                    };
                }
            } catch (_) {}

            ['visibilitychange', 'webkitvisibilitychange', 'pagehide', 'freeze'].forEach(function(ev) {
                document.addEventListener(ev, function(e) {
                    if (window.__aaBgPlay && !window._cf_chl_opt && !document.getElementById('cf-turnstile')) {
                        e.stopImmediatePropagation();
                    }
                }, true);
                window.addEventListener(ev, function(e) {
                    if (window.__aaBgPlay && !window._cf_chl_opt && !document.getElementById('cf-turnstile')) {
                        e.stopImmediatePropagation();
                    }
                }, true);
            });

            ['blur', 'focusout'].forEach(function(ev) {
                window.addEventListener(ev, function(e) {
                    if (window.__aaBgPlay && (!e || e.target === window || e.target === document)) {
                        e.stopImmediatePropagation();
                    }
                }, true);
            });

            ['play', 'playing'].forEach(function(ev) {
                document.addEventListener(ev, function(e) {
                    var el = e && e.target;
                    if (el && (el.tagName === 'VIDEO' || el.tagName === 'AUDIO')) {
                        el.__aaWantPlay = true;
                        el.__aaWasControlled = true;
                        window.__aaBgPaused = false;
                    }
                }, true);
            });

            document.addEventListener('ended', function(e) {
                var el = e && e.target;
                if (el && (el.tagName === 'VIDEO' || el.tagName === 'AUDIO')) {
                    el.__aaWantPlay = false;
                }
            }, true);

            var origPause = HTMLMediaElement.prototype.pause;
            window.__aaOrigMediaPause = origPause;
            HTMLMediaElement.prototype.pause = function() {
                var sinceTap = Date.now() - (window.__aaLastUserTap || 0);
                if (window.__aaBgPlay && !window.__aaAllowSystemPause && !this.ended) {
                    if (window.__aaInBg || (sinceTap > 1200 && this.currentTime > 0 && !this.paused)) {
                        return;
                    }
                }
                this.__aaWantPlay = false;
                return origPause.apply(this, arguments);
            };

            document.addEventListener('pause', function(e) {
                var el = e && e.target;
                if (!el || (el.tagName !== 'VIDEO' && el.tagName !== 'AUDIO')) return;
                if (window.__aaBgPlay && window.__aaInBg && !window.__aaBgPaused && el.__aaWantPlay && !el.ended) {
                    setTimeout(function() {
                        if (window.__aaBgPlay && window.__aaInBg && !window.__aaBgPaused && el.__aaWantPlay && el.paused && !el.ended) {
                            try {
                                var p = el.play();
                                if (p && p.catch) p.catch(function() {});
                            } catch (_) {}
                        }
                    }, 60);
                    return;
                }
                var sinceTap = Date.now() - (window.__aaLastUserTap || 0);
                if (!window.__aaInBg && sinceTap <= 1200) {
                    el.__aaWantPlay = false;
                }
            }, true);

            window.__aaResumeBgMedia = function() {
                if (!window.__aaBgPlay || window.__aaBgPaused) return;
                window.__aaFindMediaElements().forEach(function(el) {
                    if (el.__aaWantPlay && !el.__aaUserPaused && el.paused && !el.ended) {
                        try {
                            var p = el.play();
                            if (p && p.catch) p.catch(function() {});
                        } catch (_) {}
                    }
                });
            };

            window.__aaControlBgMedia = function(cmd, arg) {
                var list = window.__aaFindMediaElements();
                var mp = null;
                try { mp = document.getElementById('movie_player'); } catch (_) {}
                if (!list.length && !mp) return;
                var primary = null;
                for (var i = 0; i < list.length; i++) {
                    if (!list[i].paused && !list[i].ended) {
                        primary = list[i];
                        break;
                    }
                }
                if (!primary) {
                    for (var j = 0; j < list.length; j++) {
                        if (list[j].__aaWasControlled || list[j].__aaWantPlay || list[j].currentTime > 0) {
                            primary = list[j];
                            break;
                        }
                    }
                }
                if (!primary) {
                    for (var r = 0; r < list.length; r++) {
                        if (list[r].readyState >= 1 || list[r].currentSrc || list[r].srcObject) {
                            primary = list[r];
                            break;
                        }
                    }
                }
                if (!primary && list.length) primary = list[0];

                if (cmd === 'pause') {
                    window.__aaBgPaused = true;
                    window.__aaAllowSystemPause = true;
                    try {
                        if (mp && typeof mp.pauseVideo === 'function') {
                            try { mp.pauseVideo(); } catch (_) {}
                        }
                        list.forEach(function(el) {
                            if (!el.paused || el.__aaWantPlay) el.__aaWasControlled = true;
                            el.__aaWantPlay = false;
                            el.__aaUserPaused = true;
                            try {
                                if (window.__aaOrigMediaPause) {
                                    window.__aaOrigMediaPause.call(el);
                                } else {
                                    el.pause();
                                }
                            } catch (_) {}
                        });
                    } finally {
                        window.__aaAllowSystemPause = false;
                    }
                    if (window.__aaReportMediaState) window.__aaReportMediaState(true);
                } else if (cmd === 'play') {
                    window.__aaBgPaused = false;
                    try {
                        if (window.__aaAudioCtx && window.__aaAudioCtx.state === 'suspended') {
                            window.__aaAudioCtx.resume().catch(function() {});
                        }
                    } catch (_) {}
                    if (mp && typeof mp.playVideo === 'function') {
                        try { mp.playVideo(); } catch (_) {}
                    }
                    if (primary) {
                        primary.__aaWasControlled = true;
                        primary.__aaWantPlay = true;
                        primary.__aaUserPaused = false;
                        try {
                            var pp = primary.play();
                            if (pp && pp.catch) pp.catch(function() {});
                        } catch (_) {}
                    }
                    if (window.__aaReportMediaState) {
                        window.__aaReportMediaState(true);
                        setTimeout(function() { window.__aaReportMediaState(true); }, 250);
                    }
                } else if (cmd === 'toggle') {
                    var mpPlaying = false;
                    try { mpPlaying = !!(mp && typeof mp.getPlayerState === 'function' && mp.getPlayerState() === 1); } catch (_) {}
                    var elPlaying = !!(primary && !primary.paused && !primary.ended);
                    if (elPlaying || mpPlaying) {
                        window.__aaControlBgMedia('pause');
                    } else {
                        window.__aaControlBgMedia('play');
                    }
                } else if (cmd === 'rewind') {
                    try {
                        if (mp && typeof mp.getCurrentTime === 'function' && typeof mp.seekTo === 'function') {
                            mp.seekTo(Math.max(0, mp.getCurrentTime() - 10), true);
                        } else if (primary) {
                            primary.currentTime = Math.max(0, (primary.currentTime || 0) - 10);
                        }
                    } catch (_) {}
                    if (window.__aaReportMediaProgress) window.__aaReportMediaProgress();
                } else if (cmd === 'forward') {
                    try {
                        if (mp && typeof mp.getCurrentTime === 'function' && typeof mp.seekTo === 'function') {
                            var mpDur = (typeof mp.getDuration === 'function' && mp.getDuration() > 0) ? mp.getDuration() : 1e9;
                            mp.seekTo(Math.min(mpDur, mp.getCurrentTime() + 10), true);
                        } else if (primary) {
                            var dur = (typeof primary.duration === 'number' && isFinite(primary.duration)) ? primary.duration : 1e9;
                            primary.currentTime = Math.min(dur, (primary.currentTime || 0) + 10);
                        }
                    } catch (_) {}
                    if (window.__aaReportMediaProgress) window.__aaReportMediaProgress();
                } else if (cmd === 'seek') {
                    var targetSec = Math.max(0, Number(arg) || 0);
                    try {
                        if (mp && typeof mp.seekTo === 'function') {
                            mp.seekTo(targetSec, true);
                        } else if (primary) {
                            primary.currentTime = targetSec;
                        }
                    } catch (_) {}
                    if (window.__aaReportMediaProgress) window.__aaReportMediaProgress();
                } else if (cmd === 'duck_start') {
                    list.forEach(function(el) {
                        if (el.__aaOrigVol === undefined) el.__aaOrigVol = el.volume;
                        try { el.volume = Math.min(el.volume, 0.25); } catch (_) {}
                    });
                } else if (cmd === 'duck_end') {
                    list.forEach(function(el) {
                        if (el.__aaOrigVol !== undefined) {
                            try { el.volume = el.__aaOrigVol; } catch (_) {}
                        }
                    });
                }
            };
        }
    })();
""".trimIndent()

private val LOGIN_WATCHER_JS = """
    (function() {
        function hasVisiblePassword() {
            var pwds = document.querySelectorAll('input[type="password"]');
            for (var i = 0; i < pwds.length; i++) {
                var r = pwds[i].getBoundingClientRect();
                if (r.width > 0 && r.height > 0) return true;
            }
            return false;
        }
        function reportPresence() {
            if (window.AABrowseBridge && window.AABrowseBridge.onLoginFormPresence) {
                window.AABrowseBridge.onLoginFormPresence(hasVisiblePassword());
            }
        }
        reportPresence();

        if (window.__aaLoginHooked) return;
        window.__aaLoginHooked = true;

        var lastUser = '';
        var lastSentKey = '';
        var lastSentAt = 0;

        function findUsernameNear(passEl) {
            var scope = (passEl && passEl.form) ? passEl.form : (passEl && passEl.closest('div, section, main')) || document;
            var candidates = scope.querySelectorAll('input[type="email"], input[autocomplete*="username" i], input[name*="user" i], input[name*="email" i], input[name*="login" i], input[type="tel"], input[type="text"]');
            for (var i = 0; i < candidates.length; i++) {
                var v = (candidates[i].value || '').trim();
                if (v) return v;
            }
            return lastUser;
        }

        document.addEventListener('input', function(e) {
            var t = e.target;
            if (!t || t.tagName !== 'INPUT') return;
            var type = (t.type || 'text').toLowerCase();
            if (type === 'email' || type === 'text' || type === 'tel') {
                var val = (t.value || '').trim();
                if (val) lastUser = val;
            }
        }, true);

        function captureFromScope(root) {
            var searchRoot = (root && root.querySelectorAll) ? root : document;
            var pwds = searchRoot.querySelectorAll('input[type="password"]');
            if (!pwds.length && searchRoot !== document) {
                pwds = document.querySelectorAll('input[type="password"]');
            }
            for (var i = 0; i < pwds.length; i++) {
                var pEl = pwds[i];
                var pass = pEl.value || '';
                if (!pass) continue;
                var user = findUsernameNear(pEl);
                var key = location.hostname + '|' + user + '|' + pass;
                var now = Date.now();
                if (key === lastSentKey && (now - lastSentAt) < 3000) return;
                lastSentKey = key;
                lastSentAt = now;
                if (window.AABrowseBridge && window.AABrowseBridge.onLoginSubmitted) {
                    window.AABrowseBridge.onLoginSubmitted(location.href, user, pass);
                }
                return;
            }
        }

        document.addEventListener('submit', function(e) {
            captureFromScope(e.target);
        }, true);

        document.addEventListener('click', function(e) {
            var btn = e.target && e.target.closest ? e.target.closest('button, input[type="submit"], [role="button"]') : null;
            if (btn) {
                captureFromScope(btn.form || document);
            }
        }, true);

        document.addEventListener('keydown', function(e) {
            if (e.key === 'Enter' && e.target && e.target.tagName === 'INPUT') {
                captureFromScope(e.target.form || document);
            }
        }, true);

        document.addEventListener('focusin', function(e) {
            if (e.target && e.target.tagName === 'INPUT') {
                setTimeout(reportPresence, 80);
            }
        }, true);

        if (window.MutationObserver && document.body) {
            var obsTimer = null;
            var mo = new MutationObserver(function() {
                if (obsTimer) return;
                obsTimer = setTimeout(function() {
                    obsTimer = null;
                    reportPresence();
                }, 450);
            });
            mo.observe(document.body, { childList: true, subtree: true });
        }
    })();
""".trimIndent()

private val MEDIA_PLAYBACK_WATCHER_JS = """
    (function() {
        function getAllMedia() {
            if (window.__aaFindMediaElements) return window.__aaFindMediaElements();
            return Array.prototype.slice.call(document.querySelectorAll('video, audio'));
        }
        function isAnyMediaPlaying() {
            var els = getAllMedia();
            for (var i = 0; i < els.length; i++) {
                var el = els[i];
                if (!el.paused && !el.ended) return true;
            }
            return false;
        }
        function findPrimaryMedia() {
            var els = getAllMedia();
            for (var i = 0; i < els.length; i++) {
                if (!els[i].paused && !els[i].ended) return els[i];
            }
            for (var j = 0; j < els.length; j++) {
                if (els[j].__aaWasControlled || els[j].currentTime > 0) return els[j];
            }
            return els[0] || null;
        }
        window.__aaReportMediaProgress = function() {
            if (!window.AABrowseBridge || !window.AABrowseBridge.onMediaProgress) return;
            var el = findPrimaryMedia();
            if (!el) return;
            var playing = (!el.paused && !el.ended) || isAnyMediaPlaying();
            var posMs = Math.max(0, Math.round((el.currentTime || 0) * 1000));
            var durMs = (typeof el.duration === 'number' && isFinite(el.duration) && el.duration > 0)
                ? Math.round(el.duration * 1000)
                : -1;
            window.AABrowseBridge.onMediaProgress(playing, posMs, durMs);
        };
        var pauseDebounce = null;
        window.__aaReportMediaState = function(immediate) {
            var playing = isAnyMediaPlaying();
            if (playing) {
                if (pauseDebounce) {
                    clearTimeout(pauseDebounce);
                    pauseDebounce = null;
                }
                if (window.__aaLastReportedPlaying !== true) {
                    window.__aaLastReportedPlaying = true;
                    if (window.AABrowseBridge && window.AABrowseBridge.onMediaPlaying) {
                        window.AABrowseBridge.onMediaPlaying(true);
                    }
                }
                window.__aaReportMediaProgress();
                return;
            }
            var notifyStopped = function() {
                pauseDebounce = null;
                var stillPlaying = isAnyMediaPlaying();
                if (window.__aaLastReportedPlaying !== stillPlaying) {
                    window.__aaLastReportedPlaying = stillPlaying;
                    if (window.AABrowseBridge && window.AABrowseBridge.onMediaPlaying) {
                        window.AABrowseBridge.onMediaPlaying(stillPlaying);
                    }
                }
                window.__aaReportMediaProgress();
            };
            if (immediate) {
                if (pauseDebounce) clearTimeout(pauseDebounce);
                notifyStopped();
            } else if (!pauseDebounce) {
                pauseDebounce = setTimeout(notifyStopped, 250);
            }
        };
        if (window.__aaMediaWatcherHooked) {
            window.__aaReportMediaState(true);
            return;
        }
        window.__aaMediaWatcherHooked = true;
        window.__aaLastReportedPlaying = null;
        ['play', 'playing'].forEach(function(ev) {
            document.addEventListener(ev, function(e) {
                var t = e && e.target;
                if (t && (t.tagName === 'VIDEO' || t.tagName === 'AUDIO')) {
                    window.__aaReportMediaState(true);
                }
            }, true);
        });
        ['pause', 'ended', 'emptied', 'abort'].forEach(function(ev) {
            document.addEventListener(ev, function(e) {
                var t = e && e.target;
                if (t && (t.tagName === 'VIDEO' || t.tagName === 'AUDIO')) {
                    window.__aaReportMediaState(false);
                }
            }, true);
        });
        document.addEventListener('seeked', function(e) {
            var t = e && e.target;
            if (t && (t.tagName === 'VIDEO' || t.tagName === 'AUDIO')) {
                window.__aaReportMediaProgress();
            }
        }, true);
        window.addEventListener('yt-navigate-finish', function() {
            setTimeout(function() { window.__aaReportMediaState(false); }, 300);
        }, true);
        setInterval(function() {
            if (isAnyMediaPlaying()) {
                if (window.__aaLastReportedPlaying !== true) {
                    window.__aaReportMediaState(true);
                } else {
                    window.__aaReportMediaProgress();
                }
            }
        }, 1200);
        window.__aaReportMediaState(true);
    })();
""".trimIndent()

private val YOUTUBE_COMPAT_JS = """
    (function() {
        if (window.__aaYtCompatHooked) return;
        window.__aaYtCompatHooked = true;
        window.__aaYtLastTap = Date.now();
        var lastHref = location.href;
        var recoverWindowStart = 0;
        var recoverCount = 0;

        ['pointerdown', 'touchstart', 'keydown', 'click'].forEach(function(ev) {
            document.addEventListener(ev, function() {
                window.__aaYtLastTap = Date.now();
            }, true);
        });

        document.addEventListener('play', function(e) {
            var v = e && e.target;
            if (v && v.tagName === 'VIDEO') {
                v.__aaUserPaused = false;
                v.__aaSeenPlayback = true;
            }
        }, true);

        document.addEventListener('playing', function(e) {
            var v = e && e.target;
            if (v && v.tagName === 'VIDEO') {
                v.__aaUserPaused = false;
                v.__aaSeenPlayback = true;
            }
        }, true);

        document.addEventListener('pause', function(e) {
            var v = e && e.target;
            if (!v || v.tagName !== 'VIDEO') return;
            var sinceTap = Date.now() - (window.__aaYtLastTap || 0);
            if (!window.__aaInBg && sinceTap <= 1400) {
                v.__aaUserPaused = true;
            }
        }, true);

        function checkYoutubeHealth() {
            try {
                if (location.href !== lastHref) {
                    lastHref = location.href;
                    recoverCount = 0;
                    recoverWindowStart = 0;
                    return;
                }
                var dialogs = document.querySelectorAll('yt-confirm-dialog-renderer');
                for (var i = 0; i < dialogs.length; i++) {
                    var dlg = dialogs[i];
                    if (dlg.offsetParent !== null) {
                        var confirmBtn = dlg.querySelector('#confirm-button button, #confirm-button');
                        if (confirmBtn) {
                            confirmBtn.click();
                        }
                    }
                }
                var skipBtn = document.querySelector('.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button');
                if (skipBtn && skipBtn.offsetParent !== null) {
                    skipBtn.click();
                }
                var videos = document.querySelectorAll('video');
                for (var j = 0; j < videos.length; j++) {
                    var v = videos[j];
                    if (!v.isConnected) continue;
                    var sinceTap = Date.now() - (window.__aaYtLastTap || 0);
                    var allowBgRecover = window.__aaBgPlay && window.__aaInBg && !window.__aaBgPaused;
                    if (v.__aaSeenPlayback && !v.__aaUserPaused && !window.__aaBgPaused && v.paused && !v.ended && v.currentTime > 1.0 && v.readyState >= 2 && (allowBgRecover || sinceTap > 1600)) {
                        var now = Date.now();
                        if (now - recoverWindowStart > 15000) {
                            recoverWindowStart = now;
                            recoverCount = 0;
                        }
                        if (allowBgRecover || recoverCount < 2) {
                            recoverCount++;
                            var p = v.play();
                            if (p && p.catch) p.catch(function() {});
                        }
                    }
                }
            } catch (_) {}
        }

        setInterval(checkYoutubeHealth, 1500);
    })();
""".trimIndent()

private val HIDDEN_LINK_GUARD_JS = """
    (function() {
        try {
            function isTrustedAuthHost(host) {
                var h = (host || '').toLowerCase().replace(/^www\./, '');
                return h === 'accounts.google.com' ||
                    h.indexOf('accounts.google.') === 0 ||
                    h === 'accounts.youtube.com' ||
                    h === 'myaccount.google.com' ||
                    h === 'consent.google.com' ||
                    h === 'consent.youtube.com' ||
                    h === 'gds.google.com' ||
                    h === 'ogs.google.com' ||
                    h === 'oauth2.googleapis.com' ||
                    h === 'login.microsoftonline.com' ||
                    h === 'login.live.com' ||
                    h === 'appleid.apple.com' ||
                    h === 'oauth.reddit.com';
            }
            function isTrustedAuthUrlStr(urlStr) {
                try {
                    var u = new URL(urlStr, location.href);
                    var h = u.hostname.toLowerCase().replace(/^www\./, '');
                    if (isTrustedAuthHost(h)) return true;
                    if (h === 'github.com' && u.pathname.toLowerCase().indexOf('/login/oauth') === 0) return true;
                    if (h === 'discord.com' && u.pathname.toLowerCase().indexOf('/oauth2') === 0) return true;
                } catch (_) {}
                return false;
            }
            function isCfChallengeNow() {
                return location.hostname === 'challenges.cloudflare.com' ||
                    location.pathname.indexOf('/cdn-cgi/') === 0 ||
                    location.search.indexOf('__cf_chl_') !== -1 ||
                    !!window._cf_chl_opt ||
                    !!document.getElementById('challenge-form') ||
                    !!document.getElementById('cf-turnstile') ||
                    !!document.getElementById('challenge-stage') ||
                    !!document.getElementById('challenge-running') ||
                    !!document.querySelector('script[src*="challenges.cloudflare.com"], iframe[src*="challenges.cloudflare.com"]') ||
                    (document.title && (document.title.indexOf('Just a moment') !== -1 || document.title.indexOf('Attention Required') !== -1));
            }
            if (isCfChallengeNow() || isTrustedAuthHost(location.hostname)) {
                return;
            }
            if (window.__aaHiddenGuardHooked) return;
            window.__aaHiddenGuardHooked = true;

            var TAP_WINDOW_MS = 2600;
            window.__aaLastTap = { mainUrl: '', isTrap: false, anchorEl: null, at: 0 };

            function resolveHttpUrl(raw) {
                if (!raw || typeof raw !== 'string') return '';
                var trimmed = raw.trim();
                if (!trimmed || trimmed === '#' || /^javascript:/i.test(trimmed)) return '';
                try {
                    var u = new URL(trimmed, location.href);
                    if (u.protocol === 'http:' || u.protocol === 'https:') return u.href;
                } catch (_) {}
                return '';
            }

            function normalizeUrl(urlStr) {
                try {
                    var u = new URL(urlStr, location.href);
                    var host = u.hostname.toLowerCase().replace(/^www\./, '');
                    var path = u.pathname.replace(/\/+$/, '') || '/';
                    return u.protocol + '//' + host + path + u.search;
                } catch (_) {
                    return (urlStr || '').split('#')[0].replace(/\/+$/, '').toLowerCase();
                }
            }

            function urlsMatch(a, b) {
                if (!a || !b) return false;
                var na = normalizeUrl(a);
                var nb = normalizeUrl(b);
                if (na === nb) return true;
                var ba = na.split('?')[0];
                var bb = nb.split('?')[0];
                return ba === bb && (na.indexOf(nb) === 0 || nb.indexOf(na) === 0);
            }

            function isSameSiteUrl(urlStr) {
                try {
                    var u = new URL(urlStr, location.href);
                    var h1 = u.hostname.toLowerCase().replace(/^www\./, '');
                    var h2 = location.hostname.toLowerCase().replace(/^www\./, '');
                    if (h1 === h2) return true;
                    var p1 = h1.split('.');
                    var p2 = h2.split('.');
                    if (p1.length >= 2 && p2.length >= 2) {
                        return p1.slice(-2).join('.') === p2.slice(-2).join('.');
                    }
                } catch (_) {}
                return false;
            }

            function isOverlayTrapNode(node) {
                if (!node || node.nodeType !== 1) return false;
                if (node === document.body || node === documentElementOrBody(node)) return false;
                try {
                    var st = window.getComputedStyle(node);
                    var op = parseFloat(st.opacity || '1');
                    if (op < 0.08 || st.visibility === 'hidden' || st.display === 'none') {
                        return true;
                    }
                    var rect = node.getBoundingClientRect();
                    var posOverlay = (st.position === 'fixed' || st.position === 'absolute');
                    if (posOverlay && rect.width >= (window.innerWidth * 0.82) && rect.height >= (window.innerHeight * 0.65)) {
                        var hasText = ((node.innerText || '').trim().length > 0);
                        var hasContent = !!node.querySelector('img,video,svg,input,button,canvas,textarea,select');
                        if (!hasText && !hasContent) return true;
                    }
                } catch (_) {}
                return false;
            }

            function documentElementOrBody(node) {
                return node === document.documentElement ? node : document.body;
            }

            function hasTrapAncestor(el) {
                var cur = el;
                for (var i = 0; i < 4 && cur && cur !== document.body && cur !== document.documentElement; i++) {
                    if (isOverlayTrapNode(cur)) return true;
                    cur = cur.parentElement;
                }
                return false;
            }

            function getRecentTap() {
                var t = window.__aaLastTap;
                if (!t || (Date.now() - t.at) > TAP_WINDOW_MS) return null;
                return t;
            }

            function notifyHidden(hiddenUrl, mainUrl) {
                if (!hiddenUrl) return;
                if (window.AABrowseBridge && window.AABrowseBridge.onHiddenLinkDetected) {
                    window.AABrowseBridge.onHiddenLinkDetected(hiddenUrl, mainUrl || '');
                }
            }

            function captureTap(e) {
                if (isCfChallengeNow()) return;
                var raw = e && e.target;
                var el = (raw && raw.nodeType === 1) ? raw : (raw && raw.parentElement ? raw.parentElement : null);
                if (!el) return;

                var anchor = el.closest ? el.closest('a[href]') : null;
                var trap = hasTrapAncestor(el) || (anchor ? hasTrapAncestor(anchor) : false);
                var mainUrl = '';
                var anchorEl = null;

                if (!trap && anchor) {
                    var rawHref = (anchor.getAttribute('href') || '').trim();
                    var resolved = resolveHttpUrl(anchor.href || rawHref);
                    if (resolved && rawHref !== '#' && !/^javascript:/i.test(rawHref)) {
                        mainUrl = resolved;
                        anchorEl = anchor;
                    }
                } else if (!trap) {
                    var submitBtn = el.closest ? el.closest('button[type="submit"], input[type="submit"], button:not([type])') : null;
                    if (submitBtn && submitBtn.form && submitBtn.form.action) {
                        var actionUrl = resolveHttpUrl(submitBtn.form.action);
                        if (actionUrl) mainUrl = actionUrl;
                    }
                }

                window.__aaLastTap = {
                    mainUrl: mainUrl,
                    isTrap: trap,
                    anchorEl: anchorEl,
                    at: Date.now()
                };
                if (window.AABrowseBridge && window.AABrowseBridge.onTapTargetCaptured) {
                    window.AABrowseBridge.onTapTargetCaptured(mainUrl, trap);
                }
            }

            ['pointerdown', 'touchstart', 'mousedown'].forEach(function(ev) {
                window.addEventListener(ev, captureTap, true);
            });

            window.addEventListener('click', function(e) {
                if (isCfChallengeNow()) return;
                var raw = e && e.target;
                var el = (raw && raw.nodeType === 1) ? raw : (raw && raw.parentElement ? raw.parentElement : null);
                if (!el) return;
                var anchor = el.closest ? el.closest('a[href]') : null;
                var tap = getRecentTap();

                if (anchor) {
                    var curHref = resolveHttpUrl(anchor.href || anchor.getAttribute('href'));
                    if ((hasTrapAncestor(el) || hasTrapAncestor(anchor)) && curHref) {
                        e.preventDefault();
                        e.stopImmediatePropagation();
                        notifyHidden(curHref, '');
                        return;
                    }
                    if (tap && tap.anchorEl === anchor && tap.mainUrl && curHref && !urlsMatch(curHref, tap.mainUrl) && !isTrustedAuthUrlStr(curHref)) {
                        e.preventDefault();
                        e.stopImmediatePropagation();
                        notifyHidden(curHref, tap.mainUrl);
                        return;
                    }
                }
            }, true);

            var origOpen = window.open;
            window.open = function(url, target, features) {
                if (isCfChallengeNow()) return origOpen.apply(window, arguments);
                var tap = getRecentTap();
                var mainUrl = (tap && !tap.isTrap) ? tap.mainUrl : '';
                var rawStr = (url === undefined || url === null) ? '' : String(url).trim();

                if (!rawStr || rawStr === 'about:blank') {
                    var reported = false;
                    var reportPopunder = function(val) {
                        if (reported || !val) return;
                        var res = resolveHttpUrl(String(val));
                        if (res) {
                            if ((!tap || !tap.isTrap) && isTrustedAuthUrlStr(res)) {
                                reported = true;
                                origOpen.call(window, res, target, features);
                                return;
                            }
                            if (!tap || tap.isTrap || !mainUrl || !urlsMatch(res, mainUrl)) {
                                reported = true;
                                notifyHidden(res, mainUrl);
                            }
                        }
                    };
                    var fakeLoc = {
                        get href() { return 'about:blank'; },
                        set href(v) { reportPopunder(v); },
                        assign: function(v) { reportPopunder(v); },
                        replace: function(v) { reportPopunder(v); }
                    };
                    return {
                        closed: false,
                        opener: window,
                        focus: function() {},
                        blur: function() {},
                        close: function() {},
                        get location() { return fakeLoc; },
                        set location(v) { reportPopunder(v); },
                        document: { open: function() {}, write: function() {}, close: function() {}, location: fakeLoc }
                    };
                }

                var resolved = resolveHttpUrl(rawStr);
                if (resolved) {
                    if ((!tap || !tap.isTrap) && isTrustedAuthUrlStr(resolved)) {
                        return origOpen.apply(window, arguments);
                    }
                    if (tap && !tap.isTrap && mainUrl && urlsMatch(resolved, mainUrl)) {
                        return origOpen.apply(window, arguments);
                    }
                    notifyHidden(resolved, mainUrl);
                    return null;
                }
                return origOpen.apply(window, arguments);
            };

            var origAnchorClick = HTMLAnchorElement.prototype.click;
            HTMLAnchorElement.prototype.click = function() {
                if (isCfChallengeNow()) return origAnchorClick.apply(this, arguments);
                var resolved = resolveHttpUrl(this.href || this.getAttribute('href'));
                if (resolved) {
                    var tap = getRecentTap();
                    var mainUrl = (tap && !tap.isTrap) ? tap.mainUrl : '';
                    if ((!tap || !tap.isTrap) && isTrustedAuthUrlStr(resolved)) {
                        return origAnchorClick.apply(this, arguments);
                    }
                    var isExplicitDownload = this.hasAttribute('download') && isSameSiteUrl(resolved);
                    var matchesUserTap = tap && !tap.isTrap &&
                        (this === tap.anchorEl || (mainUrl && urlsMatch(resolved, mainUrl)));
                    if (!isExplicitDownload && (!matchesUserTap || isOverlayTrapNode(this))) {
                        notifyHidden(resolved, mainUrl);
                        return;
                    }
                }
                return origAnchorClick.apply(this, arguments);
            };
        } catch (_) {}
    })();
""".trimIndent()

internal fun buildWebAudioDspJs(config: AudioEffectConfig): String {
    val payloadJson = AudioDspMath.toWebAudioPayloadJson(config)
    return """
        (function() {
            var cfg = $payloadJson;
            window.__aaDspConfig = cfg;

            if (window.__aaWebAudioDspInstalled) {
                if (window.__aaUpdateDspConfig) window.__aaUpdateDspConfig(cfg);
                return;
            }
            window.__aaWebAudioDspInstalled = true;

            var AC = window.AudioContext || window.webkitAudioContext;
            if (!AC) {
                window.__aaUpdateDspConfig = function(next) { window.__aaDspConfig = next; };
                return;
            }

            var dsp = null;
            var hookedElements = [];
            var hookedSet = (typeof WeakSet === 'function') ? new WeakSet() : null;
            var impulseCache = {};
            var lastActiveReport = null;

            function syncBridgeState() {
                var active = false;
                var enabled = !!(window.__aaDspConfig && window.__aaDspConfig.enabled);
                if (enabled && hookedElements.length > 0) {
                    for (var i = 0; i < hookedElements.length; i++) {
                        var el = hookedElements[i];
                        if (el && el.isConnected && !el.paused && !el.ended && el.readyState >= 2) {
                            active = true;
                            break;
                        }
                    }
                }
                if (active !== lastActiveReport) {
                    lastActiveReport = active;
                    try {
                        if (window.AABrowseBridge && window.AABrowseBridge.onWebAudioDspActive) {
                            window.AABrowseBridge.onWebAudioDspActive(active);
                        }
                    } catch (_) {}
                }
            }

            // Warm damped room impulse with pre-delay gap and high-cut damping (no harsh plastic hiss)
            function buildImpulse(ctx, room) {
                if (!room || room === 'NONE') return null;
                if (impulseCache[room]) return impulseCache[room];
                var duration = 0.65;
                var decay = 3.6;
                var lpAlpha = 0.22;
                if (room === 'SMALL_ROOM') { duration = 0.42; decay = 4.2; lpAlpha = 0.26; }
                else if (room === 'MEDIUM_ROOM') { duration = 0.72; decay = 3.5; lpAlpha = 0.22; }
                else if (room === 'LARGE_ROOM') { duration = 1.05; decay = 3.0; lpAlpha = 0.19; }
                else if (room === 'MEDIUM_HALL') { duration = 1.35; decay = 2.6; lpAlpha = 0.16; }
                else if (room === 'LARGE_HALL') { duration = 1.75; decay = 2.2; lpAlpha = 0.14; }
                else if (room === 'PLATE') { duration = 0.90; decay = 3.2; lpAlpha = 0.28; }
                var rate = ctx.sampleRate || 44100;
                var preDelaySamples = Math.floor(rate * 0.014);
                var len = Math.max(2048, Math.floor(rate * duration));
                var buf = ctx.createBuffer(2, len, rate);
                for (var ch = 0; ch < 2; ch++) {
                    var data = buf.getChannelData(ch);
                    var lp1 = 0.0;
                    var lp2 = 0.0;
                    var hpPrevIn = 0.0;
                    var hpPrevOut = 0.0;
                    for (var i = 0; i < len; i++) {
                        if (i < preDelaySamples) {
                            data[i] = 0.0;
                            continue;
                        }
                        var progress = (i - preDelaySamples) / Math.max(1, len - preDelaySamples);
                        var attack = Math.min(1.0, (i - preDelaySamples) / Math.max(1, rate * 0.018));
                        var env = attack * Math.pow(1 - progress, decay);
                        var raw = (Math.random() * 2 - 1) * env * 0.20;
                        // Warm 2-pole low-pass + 180Hz high-pass to eliminate metallic/watery static
                        lp1 += lpAlpha * (raw - lp1);
                        lp2 += lpAlpha * (lp1 - lp2);
                        var hp = 0.975 * (hpPrevOut + lp2 - hpPrevIn);
                        hpPrevIn = lp2;
                        hpPrevOut = hp;
                        data[i] = hp;
                    }
                }
                impulseCache[room] = buf;
                return buf;
            }

            function ensureDsp() {
                if (dsp) return dsp;
                var ctx;
                try {
                    ctx = new AC({ latencyHint: 'playback' });
                } catch (_) {
                    ctx = new AC();
                }

                var inputNode = ctx.createGain();
                var preGain = ctx.createGain();
                preGain.gain.value = 1.0;

                var bassShelf = ctx.createBiquadFilter();
                bassShelf.type = 'lowshelf';
                bassShelf.frequency.value = 75;

                inputNode.connect(preGain);
                preGain.connect(bassShelf);

                var eqFilters = [];
                var head = bassShelf;
                for (var i = 0; i < 20; i++) {
                    var f = ctx.createBiquadFilter();
                    f.type = 'peaking';
                    f.Q.value = 2.35;
                    f.frequency.value = 1000;
                    f.gain.value = 0;
                    head.connect(f);
                    head = f;
                    eqFilters.push(f);
                }

                // Pure zero-phase-shift linear Mid-Side matrix (crystal clear vocals + wide stereo)
                var splitter = ctx.createChannelSplitter(2);
                head.connect(splitter);

                var midL = ctx.createGain(); midL.gain.value = 0.5;
                var midR = ctx.createGain(); midR.gain.value = 0.5;
                var midBus = ctx.createGain(); midBus.gain.value = 1.0;
                splitter.connect(midL, 0);
                splitter.connect(midR, 1);
                midL.connect(midBus);
                midR.connect(midBus);

                var sideL = ctx.createGain(); sideL.gain.value = 0.5;
                var sideR = ctx.createGain(); sideR.gain.value = -0.5;
                var sideBus = ctx.createGain(); sideBus.gain.value = 1.0;
                splitter.connect(sideL, 0);
                splitter.connect(sideR, 1);
                sideL.connect(sideBus);
                sideR.connect(sideBus);

                var midToL = ctx.createGain(); midToL.gain.value = 1.0;
                var midToR = ctx.createGain(); midToR.gain.value = 1.0;
                var sideWideToL = ctx.createGain(); sideWideToL.gain.value = 1.0;
                var sideWideToR = ctx.createGain(); sideWideToR.gain.value = -1.0;

                midBus.connect(midToL);
                midBus.connect(midToR);
                sideBus.connect(sideWideToL);
                sideBus.connect(sideWideToR);

                var leftStage = ctx.createGain(); leftStage.gain.value = 1.0;
                var rightStage = ctx.createGain(); rightStage.gain.value = 1.0;
                midToL.connect(leftStage);
                sideWideToL.connect(leftStage);

                midToR.connect(rightStage);
                sideWideToR.connect(rightStage);

                var merger = ctx.createChannelMerger(2);
                leftStage.connect(merger, 0, 0);
                rightStage.connect(merger, 0, 1);

                // Dry + Warm Damped Convolver + Loudness + Transparent Brickwall Safety Limiter
                var dryGain = ctx.createGain(); dryGain.gain.value = 1.0;
                var wetGain = ctx.createGain(); wetGain.gain.value = 0.0;
                var convolver = ctx.createConvolver();
                merger.connect(dryGain);
                merger.connect(convolver);
                convolver.connect(wetGain);

                var postGain = ctx.createGain(); postGain.gain.value = 1.0;
                dryGain.connect(postGain);
                wetGain.connect(postGain);

                var limiter = ctx.createDynamicsCompressor();
                limiter.threshold.value = -0.5;
                limiter.knee.value = 0.5;
                limiter.ratio.value = 12.0;
                limiter.attack.value = 0.001;
                limiter.release.value = 0.05;

                postGain.connect(limiter);
                limiter.connect(ctx.destination);

                dsp = {
                    ctx: ctx,
                    input: inputNode,
                    preGain: preGain,
                    bassShelf: bassShelf,
                    eqFilters: eqFilters,
                    midBus: midBus,
                    sideWideToL: sideWideToL,
                    sideWideToR: sideWideToR,
                    leftStage: leftStage,
                    rightStage: rightStage,
                    dryGain: dryGain,
                    wetGain: wetGain,
                    convolver: convolver,
                    postGain: postGain,
                    lastRoom: 'NONE'
                };
                return dsp;
            }

            function applyParams(c) {
                if (!dsp) return;
                var now = dsp.ctx.currentTime;
                var t = 0.03;
                if (!c || !c.enabled) {
                    dsp.preGain.gain.setTargetAtTime(1.0, now, t);
                    dsp.bassShelf.gain.setTargetAtTime(0, now, t);
                    for (var i = 0; i < 20; i++) {
                        dsp.eqFilters[i].gain.setTargetAtTime(0, now, t);
                    }
                    dsp.midBus.gain.setTargetAtTime(1.0, now, t);
                    dsp.sideWideToL.gain.setTargetAtTime(1.0, now, t);
                    dsp.sideWideToR.gain.setTargetAtTime(-1.0, now, t);
                    dsp.leftStage.gain.setTargetAtTime(1.0, now, t);
                    dsp.rightStage.gain.setTargetAtTime(1.0, now, t);
                    dsp.wetGain.gain.setTargetAtTime(0.0, now, t);
                    dsp.dryGain.gain.setTargetAtTime(1.0, now, t);
                    dsp.postGain.gain.setTargetAtTime(1.0, now, t);
                    return;
                }

                var activeBands = Math.min(20, c.bandCount || 16);
                var qVal = activeBands <= 8 ? 1.25 : (activeBands <= 16 ? 2.35 : 2.85);
                var freqs = c.freqs || [];
                var gains = c.gains || [];
                var maxPosDb = 0.0;
                for (var j = 0; j < 20; j++) {
                    var node = dsp.eqFilters[j];
                    if (j < activeBands && j < freqs.length && j < gains.length) {
                        var g = gains[j];
                        if (g > maxPosDb) maxPosDb = g;
                        node.Q.setTargetAtTime(qVal, now, t);
                        node.frequency.setTargetAtTime(Math.max(20, freqs[j]), now, t);
                        node.gain.setTargetAtTime(g, now, t);
                    } else {
                        node.gain.setTargetAtTime(0, now, t);
                    }
                }

                var subScale = (typeof c.subGain === 'number') ? c.subGain : 1.0;
                var bassDb = (c.bassBoost || 0) * 7.5 * Math.min(1.25, Math.max(0.18, subScale));
                dsp.bassShelf.gain.setTargetAtTime(bassDb, now, t);

                // Automatic input headroom trim prevents 0 dBFS clipping & crackle on high EQ boosts
                var totalPeak = Math.max(maxPosDb, bassDb * 0.65);
                var trimDb = totalPeak > 2.0 ? -Math.min(6.0, (totalPeak - 2.0) * 0.42) : 0.0;
                dsp.preGain.gain.setTargetAtTime(Math.pow(10, trimDb / 20.0), now, t);

                var rawWidth = (typeof c.stereoWidth === 'number') ? c.stereoWidth : (1.0 + (c.virtualizer3D || 0) * 0.45);
                var width = Math.min(1.42, Math.max(0.90, 1.0 + (rawWidth - 1.0) * 0.65));
                var center = (typeof c.centerGain === 'number') ? c.centerGain : 1.0;
                dsp.midBus.gain.setTargetAtTime(0.88 + 0.12 * center, now, t);
                dsp.sideWideToL.gain.setTargetAtTime(width, now, t);
                dsp.sideWideToR.gain.setTargetAtTime(-width, now, t);

                dsp.leftStage.gain.setTargetAtTime((typeof c.leftGain === 'number') ? c.leftGain : 1.0, now, t);
                dsp.rightStage.gain.setTargetAtTime((typeof c.rightGain === 'number') ? c.rightGain : 1.0, now, t);

                var room = c.reverbRoom || 'NONE';
                if (room === 'NONE') {
                    dsp.wetGain.gain.setTargetAtTime(0.0, now, t);
                    dsp.dryGain.gain.setTargetAtTime(1.0, now, t);
                } else {
                    if (dsp.lastRoom !== room) {
                        var imp = buildImpulse(dsp.ctx, room);
                        if (imp) dsp.convolver.buffer = imp;
                        dsp.lastRoom = room;
                    }
                    var wet = 0.08;
                    if (room === 'SMALL_ROOM') wet = 0.05;
                    else if (room === 'MEDIUM_ROOM') wet = 0.08;
                    else if (room === 'LARGE_ROOM') wet = 0.10;
                    else if (room === 'MEDIUM_HALL') wet = 0.12;
                    else if (room === 'LARGE_HALL') wet = 0.14;
                    else if (room === 'PLATE') wet = 0.09;
                    dsp.wetGain.gain.setTargetAtTime(wet, now, t);
                    dsp.dryGain.gain.setTargetAtTime(0.96, now, t);
                }

                var loud = 1.0 + (c.loudnessGain || 0) * 0.30;
                dsp.postGain.gain.setTargetAtTime(loud, now, t);
            }

            function isUntaintedMediaElement(el) {
                if (!el) return false;
                var curSrc = (el.currentSrc || el.getAttribute('src') || el.src || '').trim();
                if (!curSrc) {
                    var srcTag = el.querySelector && el.querySelector('source[src]');
                    if (srcTag) {
                        curSrc = (srcTag.getAttribute('src') || '').trim();
                    } else {
                        return !!el.srcObject || el.readyState >= 1;
                    }
                }
                var lower = curSrc.toLowerCase();
                if (lower.indexOf('blob:') === 0 || lower.indexOf('data:') === 0 || lower.indexOf('file:') === 0 || lower.indexOf('about:') === 0) {
                    return true;
                }
                if (el.crossOrigin && el.crossOrigin.length > 0) return true;
                try {
                    var u = new URL(curSrc, location.href);
                    if (u.origin === location.origin) return true;
                } catch (_) {}
                return false;
            }

            function hookElement(el) {
                if (!el || !window.__aaDspConfig || !window.__aaDspConfig.enabled) return;
                if (el.__aaDspHooked || (hookedSet && hookedSet.has(el))) {
                    syncBridgeState();
                    return;
                }
                if (el.__aaDspBlockedCrossOrigin) return;
                if (!isUntaintedMediaElement(el)) {
                    if (el.currentSrc) el.__aaDspBlockedCrossOrigin = true;
                    return;
                }
                try {
                    var d = ensureDsp();
                    if (d.ctx.state === 'suspended') {
                        d.ctx.resume().catch(function() {});
                    }
                    var srcNode = d.ctx.createMediaElementSource(el);
                    srcNode.connect(d.input);
                    el.__aaDspHooked = true;
                    hookedElements.push(el);
                    if (hookedSet) hookedSet.add(el);
                    applyParams(window.__aaDspConfig);
                    syncBridgeState();
                } catch (_) {}
            }

            function scanAllMedia() {
                if (!window.__aaDspConfig || !window.__aaDspConfig.enabled) {
                    syncBridgeState();
                    return;
                }
                var list = document.querySelectorAll('video, audio');
                for (var i = 0; i < list.length; i++) {
                    var el = list[i];
                    if (!el.paused || el.currentSrc || el.readyState >= 1) {
                        hookElement(el);
                    }
                }
                syncBridgeState();
            }

            window.__aaUpdateDspConfig = function(nextCfg) {
                window.__aaDspConfig = nextCfg;
                if (nextCfg && nextCfg.enabled) {
                    scanAllMedia();
                }
                if (dsp) {
                    if (nextCfg && nextCfg.enabled && dsp.ctx.state === 'suspended') {
                        dsp.ctx.resume().catch(function() {});
                    }
                    applyParams(nextCfg);
                }
                syncBridgeState();
            };

            ['play', 'playing', 'loadeddata'].forEach(function(ev) {
                document.addEventListener(ev, function(e) {
                    var t = e && e.target;
                    if (t && (t.tagName === 'VIDEO' || t.tagName === 'AUDIO')) {
                        hookElement(t);
                        if (dsp && dsp.ctx.state === 'suspended') {
                            dsp.ctx.resume().catch(function() {});
                        }
                        syncBridgeState();
                    }
                }, true);
            });

            ['pause', 'ended', 'emptied'].forEach(function(ev) {
                document.addEventListener(ev, function(e) {
                    var t = e && e.target;
                    if (t && (t.tagName === 'VIDEO' || t.tagName === 'AUDIO')) {
                        setTimeout(syncBridgeState, 40);
                    }
                }, true);
            });

            window.addEventListener('pagehide', function() {
                lastActiveReport = false;
                try {
                    if (window.AABrowseBridge && window.AABrowseBridge.onWebAudioDspActive) {
                        window.AABrowseBridge.onWebAudioDspActive(false);
                    }
                } catch (_) {}
            }, true);

            ['pointerdown', 'touchstart', 'click'].forEach(function(ev) {
                document.addEventListener(ev, function() {
                    if (dsp && dsp.ctx.state === 'suspended') {
                        dsp.ctx.resume().catch(function() {});
                    }
                }, true);
            });

            if (window.MutationObserver && document.documentElement) {
                var dspTimer = null;
                var obs = new MutationObserver(function() {
                    if (dspTimer) return;
                    dspTimer = setTimeout(function() {
                        dspTimer = null;
                        scanAllMedia();
                    }, 350);
                });
                obs.observe(document.documentElement, { childList: true, subtree: true });
            }

            scanAllMedia();
        })();
    """.trimIndent()
}



