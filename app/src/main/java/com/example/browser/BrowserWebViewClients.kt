package com.example.browser

import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Message
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.RequiresApi
import com.example.adblock.AdBlockEngine
import com.example.adblock.BlockedRequestLog
import com.example.audio.AudioEffectConfig
import com.example.audio.WebAudioDspScript
import com.example.data.local.CosmeticRuleEntity
import com.example.data.local.CustomAdRuleEntity
import com.example.data.local.ExtensionEntity
import com.example.data.local.SiteSettingEntity
import com.example.data.local.UserscriptEntity
import com.example.data.prefs.BrowserSettings
import com.example.extensions.ChromeExtensionEngine

data class LinkContextAction(
    val url: String,
    val isImage: Boolean
)

internal class AABrowseJsBridge(
    private val tabId: String,
    private val onElementPicked: (tabId: String, host: String, selector: String) -> Unit,
    private val onLoginSubmittedCallback: (tabId: String, pageUrl: String, username: String, password: String) -> Unit,
    private val onLoginFormPresenceCallback: (tabId: String, hasPasswordField: Boolean) -> Unit,
    private val onMediaPlayingCallback: (tabId: String, isPlaying: Boolean) -> Unit,
    private val onTapTargetCapturedCallback: (tabId: String, mainUrl: String?, isTrap: Boolean) -> Unit,
    private val onHiddenLinkDetectedCallback: (tabId: String, hiddenUrl: String, mainUrl: String?) -> Unit,
    private val onWebAudioHookCountChangedCallback: (tabId: String, count: Int) -> Unit = { _, _ -> }
) {
    @JavascriptInterface
    fun onElementSelected(host: String, selector: String) {
        onElementPicked(tabId, host, selector)
    }

    @JavascriptInterface
    fun onLoginSubmitted(pageUrl: String, username: String, password: String) {
        onLoginSubmittedCallback(tabId, pageUrl, username, password)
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
    fun onTapTargetCaptured(mainUrl: String, isTrap: Boolean) {
        onTapTargetCapturedCallback(tabId, mainUrl.ifBlank { null }, isTrap)
    }

    @JavascriptInterface
    fun onHiddenLinkDetected(hiddenUrl: String, mainUrl: String) {
        if (HiddenLinkGuard.isHttpOrHttps(hiddenUrl)) {
            onHiddenLinkDetectedCallback(tabId, hiddenUrl.trim(), mainUrl.trim().ifBlank { null })
        }
    }

    @JavascriptInterface
    fun onWebAudioActiveCount(count: Int) {
        onWebAudioHookCountChangedCallback(tabId, count.coerceAtLeast(0))
    }
}

internal fun createBrowserWebViewClient(
    tabId: String,
    wv: WebView,
    pool: WebViewPool,
    adBlockEngine: AdBlockEngine,
    seenCapturedUrls: MutableSet<String>,
    getSettings: () -> BrowserSettings,
    getAudioEffectConfig: () -> AudioEffectConfig,
    getCustomRules: () -> List<CustomAdRuleEntity>,
    getSiteSettings: () -> List<SiteSettingEntity>,
    getCosmeticRules: () -> List<CosmeticRuleEntity>,
    getUserscripts: () -> List<UserscriptEntity>,
    getExtensions: () -> List<ExtensionEntity>,
    getExtDnrPatterns: () -> List<String>,
    getTab: () -> BrowserTab,
    onPageStarted: (String, String, Boolean, Boolean) -> Unit,
    onPageFinished: (String, String, String?, Boolean, Boolean) -> Unit,
    onRequestBlocked: (String, BlockedRequestLog) -> Unit,
    onResourceCaptured: (String, CapturedResource) -> Unit,
    onBulkMediaDiscovered: (String, List<CapturedResource>) -> Unit,
    onHiddenLinkRequested: (String, String, String?) -> Unit,
    onPageLoadError: (String, WebLoadError) -> Unit,
    onMediaPlayingChanged: (String, Boolean) -> Unit,
    onWebAudioHookCountChanged: (String, Int) -> Unit,
    onRenderProcessCrashed: (String) -> Unit
): WebViewClient = object : WebViewClient() {
    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
    ): WebResourceResponse? {
        val reqUrl = request?.url?.toString() ?: return null

        getExtensions().firstOrNull { ext ->
            ext.enabled && request.url?.host.equals(
                ChromeExtensionEngine.extensionVirtualHost(ext.id),
                ignoreCase = true
            )
        }?.let { ext ->
            return ChromeExtensionEngine.interceptExtensionAssetRequest(ext, reqUrl)
        }

        val currentSettings = getSettings()
        val useOkHttpDohFallback = !DohTunnelProxy.isProxyOverrideActive()
        if (request.isForMainFrame) {
            if (useOkHttpDohFallback &&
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
            Uri.parse(getTab().url).host?.lowercase()?.removePrefix("www.")
        }.getOrNull()
        val siteOverride = pageHost?.let { host ->
            getSiteSettings().firstOrNull { it.host.equals(host, ignoreCase = true) }
        }
        val allowlisted = currentSettings.allowlistedHosts +
            if (siteOverride?.allowAds == true) setOf(pageHost) else emptySet()

        if (!isCfSub) {
            val blockReason = adBlockEngine.shouldBlock(
                requestUrl = reqUrl,
                pageHost = pageHost,
                adBlockEnabled = currentSettings.adBlockEnabled,
                allowlistedHosts = allowlisted,
                customRules = getCustomRules(),
                extraBlockedPatterns = getExtDnrPatterns()
            )
            if (blockReason != null) {
                val reqHost = request.url?.host ?: reqUrl
                wv.post {
                    onRequestBlocked(
                        tabId,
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
                            tabId,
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
        if (scheme != "http" &&
            scheme != "https" &&
            scheme != "file" &&
            scheme != "about" &&
            scheme != "data" &&
            scheme != "blob"
        ) {
            return true
        }
        if (request.isForMainFrame) {
            val targetStr = target.toString()
            val isBypassed = pool.consumeDirectLoadUrl(tabId, targetStr)
            val currentTab = getTab()
            val evaluation = HiddenLinkGuard.evaluateHiddenNavigation(
                targetUrl = targetStr,
                currentPageUrl = view?.url ?: currentTab.url,
                isForMainFrame = request.isForMainFrame,
                isRedirect = request.isRedirect,
                hasGesture = request.hasGesture(),
                isBypassedDirectLoad = isBypassed,
                tapSnapshot = pool.getTapSnapshot(tabId)
            )
            if (evaluation.intercept) {
                wv.post {
                    onHiddenLinkRequested(
                        tabId,
                        evaluation.hiddenUrl,
                        evaluation.mainUrl
                    )
                }
                return true
            }

            if (!request.isRedirect) {
                val targetHost = target.host?.lowercase()?.removePrefix("www.")
                val override = targetHost?.let { h ->
                    getSiteSettings().firstOrNull { it.host.equals(h, ignoreCase = true) }
                }
                val desktopActive = override?.desktopMode ?: currentTab.isDesktopMode
                if (desktopActive) {
                    val rewritten = rewriteUrlForDesktopMode(targetStr, desktopMode = true)
                    if (rewritten != targetStr) {
                        pool.markDirectLoadUrl(tabId, rewritten)
                        view?.loadUrl(rewritten)
                        return true
                    }
                }
            }
        }
        return false
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        val safeUrl = url ?: return
        if (safeUrl == "about:blank" || safeUrl.startsWith("chrome-error://")) return
        seenCapturedUrls.clear()
        pool.clearTapSnapshot(tabId)
        view?.keepScreenOn = false
        onMediaPlayingChanged(tabId, false)
        onWebAudioHookCountChanged(tabId, 0)
        val isCloudflarePage = isCloudflareVerificationUrl(safeUrl)
        if (!isCloudflarePage) {
            getExtensions().filter { it.enabled }.forEach { ext ->
                val js = ChromeExtensionEngine.buildInjectionPayloadForPage(
                    ext = ext,
                    pageUrl = safeUrl,
                    targetRunAt = "document_start"
                )
                if (!js.isNullOrBlank()) {
                    view?.evaluateJavascript(js, null)
                }
            }
        }
        onPageStarted(
            tabId,
            safeUrl,
            view?.canGoBack() == true,
            view?.canGoForward() == true
        )
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        val safeUrl = url ?: return
        if (safeUrl == "about:blank" || safeUrl.startsWith("chrome-error://")) return
        val pageTitle = view?.title.orEmpty()
        val isCloudflarePage = isCloudflareVerificationUrl(safeUrl) ||
            pageTitle.contains("Just a moment", ignoreCase = true) ||
            pageTitle.contains("Attention Required", ignoreCase = true)
        val currentSettings = getSettings()
        val currentSiteSettings = getSiteSettings()
        val pageHost = runCatching {
            Uri.parse(safeUrl).host?.lowercase()?.removePrefix("www.")
        }.getOrNull()
        val siteOverride = pageHost?.let { host ->
            currentSiteSettings.firstOrNull { it.host.equals(host, ignoreCase = true) }
        }
        val isAllowlisted = (siteOverride?.allowAds == true) ||
            (pageHost != null && currentSettings.allowlistedHosts.any {
                pageHost == it || pageHost.endsWith(".$it")
            })

        if (!isCloudflarePage &&
            currentSettings.adBlockEnabled &&
            currentSettings.cosmeticFilterEnabled &&
            !isAllowlisted
        ) {
            val siteSelectors = if (pageHost != null) {
                getCosmeticRules().filter { it.host == pageHost }.map { it.cssSelector }
            } else emptyList()
            view?.evaluateJavascript(
                adBlockEngine.buildCosmeticFilterScript(siteSelectors),
                null
            )
        }

        if (!isCloudflarePage && (siteOverride?.forceContextMenu == true || currentSettings.forceContextMenuEnabled)) {
            view?.evaluateJavascript(FORCE_CONTEXT_MENU_JS, null)
        }

        if (!isCloudflarePage) {
            getUserscripts()
                .filter { it.enabled && matchesUrlPattern(safeUrl, it.urlPattern) }
                .forEach { script ->
                    view?.evaluateJavascript(script.scriptCode, null)
                }

            getExtensions().filter { it.enabled }.forEach { ext ->
                listOf("document_end", "document_idle").forEach { phase ->
                    val js = ChromeExtensionEngine.buildInjectionPayloadForPage(
                        ext = ext,
                        pageUrl = safeUrl,
                        targetRunAt = phase
                    )
                    if (!js.isNullOrBlank()) {
                        view?.evaluateJavascript(js, null)
                    }
                }
            }

            if (currentSettings.captureMediaEnabled) {
                view?.evaluateJavascript(SCAN_DOM_MEDIA_JS) { jsonResult ->
                    val discovered = parseDiscoveredMedia(jsonResult)
                    if (discovered.isNotEmpty()) {
                        onBulkMediaDiscovered(tabId, discovered)
                    }
                }
            }

            val currentTab = getTab()
            if (desktopActiveModeForUrl(safeUrl, currentTab, currentSiteSettings)) {
                view?.evaluateJavascript(DESKTOP_MODE_JS, null)
            }
            if (currentTab.isMuted) {
                view?.evaluateJavascript(buildMuteJs(true), null)
            }
            if (currentSettings.backgroundPlayEnabled) {
                view?.evaluateJavascript(
                    buildBackgroundPlayJs(enabled = true, inBackground = pool.isAppInBackground),
                    null
                )
            }
            if (safeUrl.startsWith("http://", true) || safeUrl.startsWith("https://", true)) {
                view?.evaluateJavascript(HIDDEN_LINK_GUARD_JS, null)
                view?.evaluateJavascript(LOGIN_WATCHER_JS, null)
                view?.evaluateJavascript(MEDIA_PLAYBACK_WATCHER_JS, null)
                if (pageHost != null && (pageHost == "youtube.com" || pageHost.endsWith(".youtube.com") || pageHost == "youtu.be")) {
                    view?.evaluateJavascript(YOUTUBE_COMPAT_JS, null)
                }
            }
            if (currentSettings.javaScriptEnabled && siteOverride?.jsEnabled != false) {
                view?.evaluateJavascript(
                    WebAudioDspScript.buildApplyConfigJs(getAudioEffectConfig()),
                    null
                )
            }
            view?.evaluateJavascript(BijoyUnicodeConverter.BIJOY_WEB_DOM_CONVERTER_JS, null)
        }

        onPageFinished(
            tabId,
            safeUrl,
            view?.title,
            view?.canGoBack() == true,
            view?.canGoForward() == true
        )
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
        val failingUrl = request.url?.toString() ?: getTab().url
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
            onPageLoadError(
                tabId,
                WebLoadError(
                    errorCode = code,
                    description = friendlyDesc,
                    failingUrl = failingUrl
                )
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onRenderProcessGone(
        view: WebView?,
        detail: RenderProcessGoneDetail?
    ): Boolean {
        onMediaPlayingChanged(tabId, false)
        onWebAudioHookCountChanged(tabId, 0)
        pool.destroy(tabId, rendererAlreadyGone = true)
        onRenderProcessCrashed(tabId)
        return true
    }
}

internal fun createBrowserWebChromeClient(
    tabId: String,
    pool: WebViewPool,
    onProgressChanged: (String, Int) -> Unit,
    onNavigationChanged: (String, Boolean, Boolean) -> Unit,
    onReceivedTitle: (String, String) -> Unit,
    onReceivedIcon: (String, Bitmap?) -> Unit,
    onShowFullscreenView: (View, WebChromeClient.CustomViewCallback) -> Unit,
    onHideFullscreenView: () -> Unit,
    onOpenUrlInNewTab: (String) -> Unit,
    onHiddenLinkRequested: (String, String, String?) -> Unit
): WebChromeClient = object : WebChromeClient() {
    override fun onProgressChanged(view: WebView?, newProgress: Int) {
        if (view?.url == "about:blank") return
        onProgressChanged(tabId, newProgress)
        onNavigationChanged(
            tabId,
            view?.canGoBack() == true,
            view?.canGoForward() == true
        )
    }

    override fun onReceivedTitle(view: WebView?, title: String?) {
        if (!title.isNullOrBlank() && title != "about:blank") {
            onReceivedTitle(tabId, title)
        }
    }

    override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
        onReceivedIcon(tabId, icon)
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
        val tapSnapshot = pool.getTapSnapshot(tabId)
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
                runCatching {
                    tempWebView.stopLoading()
                    tempWebView.destroy()
                }
            }
        }
        parentView.postDelayed(cleanupRunnable, 3000L)

        tempWebView.webViewClient = object : WebViewClient() {
            private fun interceptPopup(rawUrl: String?): Boolean {
                if (handled) return true
                val popupUrl = rawUrl?.trim() ?: return false
                if (popupUrl == "about:blank" || popupUrl.isEmpty()) return false
                handled = true
                parentView.removeCallbacks(cleanupRunnable)
                runCatching {
                    tempWebView.stopLoading()
                    tempWebView.destroy()
                }
                if (HiddenLinkGuard.isHttpOrHttps(popupUrl)) {
                    val tappedMain = recentTap?.mainUrl?.takeIf {
                        HiddenLinkGuard.isHttpOrHttps(it)
                    }
                    val matchesVisibleAnchor = recentTap != null &&
                        !recentTap.isTrap &&
                        tappedMain != null &&
                        HiddenLinkGuard.urlsLooselyMatch(popupUrl, tappedMain)
                    if (matchesVisibleAnchor || isCloudflareVerificationUrl(popupUrl)) {
                        onOpenUrlInNewTab(popupUrl)
                    } else {
                        onHiddenLinkRequested(
                            tabId,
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
            ): Boolean = interceptPopup(request?.url?.toString())

            override fun onPageStarted(v: WebView?, url: String?, favicon: Bitmap?) {
                interceptPopup(url)
            }
        }
        transport.webView = tempWebView
        resultMsg.sendToTarget()
        return true
    }
}
