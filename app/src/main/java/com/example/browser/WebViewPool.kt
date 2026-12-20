package com.example.browser

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.runtime.mutableStateMapOf
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.audio.AudioEffectConfig
import com.example.audio.WebAudioDspScript
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

internal data class AppliedWebConfig(
    val javaScriptEnabled: Boolean,
    val isIncognito: Boolean,
    val isDesktopMode: Boolean,
    val forceDarkWeb: Boolean,
    val textZoom: Int
)

private class BackgroundPlayWebView(context: Context) : WebView(context) {
    var keepAliveInBackground: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (isAttachedToWindow) {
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
        if (keepAliveInBackground) {
            super.onWindowVisibilityChanged(VISIBLE)
        } else {
            super.onWindowVisibilityChanged(visibility)
        }
    }

    override fun dispatchWindowVisibilityChanged(visibility: Int) {
        if (keepAliveInBackground) {
            super.dispatchWindowVisibilityChanged(VISIBLE)
        } else {
            super.dispatchWindowVisibilityChanged(visibility)
        }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        if (keepAliveInBackground) {
            super.onVisibilityChanged(changedView, VISIBLE)
        } else {
            super.onVisibilityChanged(changedView, visibility)
        }
    }

    override fun onScreenStateChanged(screenState: Int) {
        if (keepAliveInBackground && screenState != SCREEN_STATE_ON) {
            super.onScreenStateChanged(SCREEN_STATE_ON)
        } else {
            super.onScreenStateChanged(screenState)
        }
    }
}

class WebViewPool {
    private val views = mutableStateMapOf<String, WebView>()
    private val savedStates = mutableMapOf<String, Bundle>()
    private val lastUsedOrder = mutableListOf<String>()
    private val appliedConfigs = mutableMapOf<String, AppliedWebConfig>()
    private val activeStateTrack = mutableMapOf<String, Boolean>()
    private val dspDocumentStartScripts = mutableMapOf<String, ScriptHandler>()
    private val tapSnapshots = ConcurrentHashMap<String, TapTargetSnapshot>()
    private val bypassedDirectLoads = ConcurrentHashMap<String, Pair<String, Long>>()
    private var lastBackgroundPlayApplied: Boolean? = null
    private var lastAudioDspConfig: AudioEffectConfig? = null
    var onTabWebViewDestroyed: ((String) -> Unit)? = null
    internal var isAppInBackground: Boolean = false
        private set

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
            backgroundPlay -> 5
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
        beforeInitialLoad(webView)
        views[tab.id] = webView
        updateActiveStates(tab.id, backgroundPlay)

        val savedBundle = savedStates.remove(tab.id)
        if (savedBundle != null) {
            webView.restoreState(savedBundle)
        } else if (!tab.isHome) {
            markDirectLoadUrl(tab.id, tab.url)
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

    fun applyAudioDspToTab(tabId: String, config: AudioEffectConfig, evaluateNow: Boolean = true) {
        lastAudioDspConfig = config
        val wv = views[tabId] ?: return
        val js = WebAudioDspScript.buildApplyConfigJs(config)
        updateDocumentStartDspScript(tabId, wv, js)
        if (evaluateNow && appliedConfigs[tabId]?.javaScriptEnabled != false) {
            val pageUrl = wv.url.orEmpty()
            if (pageUrl.isNotBlank() &&
                pageUrl != "about:blank" &&
                !pageUrl.startsWith("chrome-error://") &&
                !isCloudflareVerificationUrl(pageUrl)
            ) {
                wv.evaluateJavascript(js, null)
            }
        }
    }

    fun applyAudioDspToAll(config: AudioEffectConfig) {
        lastAudioDspConfig = config
        val js = WebAudioDspScript.buildApplyConfigJs(config)
        views.forEach { (tabId, wv) ->
            updateDocumentStartDspScript(tabId, wv, js)
            if (appliedConfigs[tabId]?.javaScriptEnabled != false) {
                val pageUrl = wv.url.orEmpty()
                if (pageUrl.isNotBlank() &&
                    pageUrl != "about:blank" &&
                    !pageUrl.startsWith("chrome-error://") &&
                    !isCloudflareVerificationUrl(pageUrl)
                ) {
                    wv.post { wv.evaluateJavascript(js, null) }
                }
            }
        }
    }

    private fun updateDocumentStartDspScript(tabId: String, wv: WebView, js: String) {
        runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                dspDocumentStartScripts.remove(tabId)?.remove()
                dspDocumentStartScripts[tabId] = WebViewCompat.addDocumentStartJavaScript(
                    wv,
                    js,
                    setOf("*")
                )
            }
        }
    }

    fun destroy(tabId: String, rendererAlreadyGone: Boolean = false) {
        lastUsedOrder.remove(tabId)
        savedStates.remove(tabId)
        appliedConfigs.remove(tabId)
        activeStateTrack.remove(tabId)
        runCatching { dspDocumentStartScripts.remove(tabId)?.remove() }
        tapSnapshots.remove(tabId)
        bypassedDirectLoads.remove(tabId)
        onTabWebViewDestroyed?.invoke(tabId)
        views.remove(tabId)?.let { wv ->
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
        dspDocumentStartScripts.values.forEach { handler -> runCatching { handler.remove() } }
        dspDocumentStartScripts.clear()
        tapSnapshots.clear()
        bypassedDirectLoads.clear()
        lastBackgroundPlayApplied = null
        isAppInBackground = false
        val destroyedIds = views.keys.toList()
        val snapshot = views.values.toList()
        views.clear()
        destroyedIds.forEach { onTabWebViewDestroyed?.invoke(it) }
        snapshot.forEach { wv ->
            teardownWebView(wv, rendererAlreadyGone = false)
        }
    }

    private fun teardownWebView(wv: WebView, rendererAlreadyGone: Boolean) {
        (wv as? BackgroundPlayWebView)?.keepAliveInBackground = false
        (wv.parent as? ViewGroup)?.removeView(wv)
        if (!rendererAlreadyGone) {
            wv.stopLoading()
            wv.onPause()
            wv.loadUrl("about:blank")
        }
        wv.removeAllViews()
        wv.destroy()
    }

    private fun markUsed(tabId: String) {
        lastUsedOrder.remove(tabId)
        lastUsedOrder.add(tabId)
    }

    fun prepareForBackground(backgroundPlay: Boolean) {
        isAppInBackground = true
        views.values.forEach { wv ->
            (wv as? BackgroundPlayWebView)?.keepAliveInBackground = backgroundPlay
            if (backgroundPlay) {
                wv.onResume()
                wv.resumeTimers()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                }
                wv.evaluateJavascript(buildBackgroundPlayJs(enabled = true, inBackground = true), null)
            }
        }
    }

    fun onAppBackgrounded(backgroundPlay: Boolean) {
        isAppInBackground = true
        activeStateTrack.clear()
        lastBackgroundPlayApplied = null
        views.values.forEach { wv ->
            (wv as? BackgroundPlayWebView)?.keepAliveInBackground = backgroundPlay
            if (backgroundPlay) {
                wv.keepScreenOn = false
                wv.onResume()
                wv.resumeTimers()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                }
                wv.evaluateJavascript(buildBackgroundPlayJs(enabled = true, inBackground = true), null)
                listOf(150L, 500L).forEach { delayMs ->
                    wv.postDelayed({
                        if (isAppInBackground && (wv as? BackgroundPlayWebView)?.keepAliveInBackground == true) {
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
                wv.pauseTimers()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, false)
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

    fun controlBackgroundMedia(command: String) {
        val quoted = JSONObject.quote(command)
        views.values.forEach { wv ->
            wv.post {
                wv.evaluateJavascript(
                    "window.__aaControlBgMedia && window.__aaControlBgMedia($quoted);",
                    null
                )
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
                    if ((wv as? BackgroundPlayWebView)?.keepAliveInBackground == true) {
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
        views.forEach { (id, wv) ->
            (wv as? BackgroundPlayWebView)?.keepAliveInBackground = backgroundPlay
            val shouldBeActive = (id == activeTabId || backgroundPlay)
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
                    wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, false)
                }
            }
        }
    }

    private fun evictOldestIfNeeded(keepTabId: String, maxLive: Int) {
        while (views.size >= maxLive) {
            val candidateId = lastUsedOrder.firstOrNull { it != keepTabId && views.containsKey(it) }
                ?: break
            val wv = views.remove(candidateId) ?: break
            appliedConfigs.remove(candidateId)
            activeStateTrack.remove(candidateId)
            runCatching { dspDocumentStartScripts.remove(candidateId)?.remove() }
            onTabWebViewDestroyed?.invoke(candidateId)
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
