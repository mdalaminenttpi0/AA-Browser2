package com.example.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.adblock.AdBlockEngine
import com.example.adblock.BlockedRequestLog
import com.example.audio.AudioEffectConfig
import com.example.data.local.CosmeticRuleEntity
import com.example.data.local.CustomAdRuleEntity
import com.example.data.local.ExtensionEntity
import com.example.data.local.SiteSettingEntity
import com.example.data.local.UserscriptEntity
import com.example.data.prefs.BrowserSettings
import com.example.extensions.ChromeExtensionManager
import com.example.extensions.ExtensionJsBridge
import kotlinx.coroutines.delay
import org.json.JSONObject
import kotlin.math.abs

private class PullToRefreshWebContainer(context: Context) : FrameLayout(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val density = resources.displayMetrics.density
    private val triggerThresholdPx = 72f * density
    private val maxPullPx = 116f * density

    var pullEnabled: Boolean = true
    var isRefreshing: Boolean = false
    var onPullFractionChanged: (Float) -> Unit = {}
    var onRefreshTriggered: () -> Unit = {}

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
    onRequestBlocked: (String, BlockedRequestLog) -> Unit,
    onResourceCaptured: (String, CapturedResource) -> Unit,
    onBulkMediaDiscovered: (String, List<CapturedResource>) -> Unit,
    onDownloadRequested: (url: String, userAgent: String?, contentDisposition: String?, mimeType: String?) -> Unit,
    onInstallCrxUrl: (String) -> Unit,
    onOpenUrlInNewTab: (String) -> Unit,
    onHiddenLinkRequested: (tabId: String, hiddenUrl: String, mainUrl: String?) -> Unit = { _, _, _ -> },
    onPageLoadError: (tabId: String, error: WebLoadError) -> Unit = { _, _ -> },
    onFindMatchesUpdated: (Int, Int) -> Unit,
    onLongPressLink: (LinkContextAction) -> Unit,
    onElementPicked: (String, String, String) -> Unit,
    onLoginSubmitted: (String, String, String, String) -> Unit,
    onLoginFormPresence: (String, Boolean) -> Unit,
    onMediaPlayingChanged: (String, Boolean) -> Unit = { _, _ -> },
    onWebAudioHookCountChanged: (String, Int) -> Unit = { _, _ -> },
    onShowFullscreenView: (View, WebChromeClient.CustomViewCallback) -> Unit,
    onHideFullscreenView: () -> Unit,
    onRenderProcessCrashed: (String) -> Unit,
    onPullToRefresh: () -> Unit = {},
    isHostedActive: Boolean = true,
    modifier: Modifier = Modifier
) {
    val latestSettings by rememberUpdatedState(settings)
    val latestAudioConfig by rememberUpdatedState(audioEffectConfig)
    val latestCustomRules by rememberUpdatedState(customAdRules)
    val latestSiteSettings by rememberUpdatedState(siteSettings)
    val latestCosmeticRules by rememberUpdatedState(cosmeticRules)
    val latestUserscripts by rememberUpdatedState(userscripts)
    val latestExtensions by rememberUpdatedState(extensions)
    val cachedExtDnrPatterns = remember(extensions) {
        ChromeExtensionManager.extractDnrBlockPatterns(extensions)
    }
    val latestExtDnrPatterns by rememberUpdatedState(cachedExtDnrPatterns)
    val latestDark by rememberUpdatedState(isDarkTheme)
    val latestTab by rememberUpdatedState(activeTab)
    val latestOnPullToRefresh by rememberUpdatedState(onPullToRefresh)
    val latestIsHostedActive by rememberUpdatedState(isHostedActive)
    val latestOnOpenUrlInNewTab by rememberUpdatedState(onOpenUrlInNewTab)
    val latestOnHiddenLinkRequested by rememberUpdatedState(onHiddenLinkRequested)
    val latestOnPageLoadError by rememberUpdatedState(onPageLoadError)
    val latestOnWebAudioHookCountChanged by rememberUpdatedState(onWebAudioHookCountChanged)

    var pullFraction by remember(activeTab.id) { mutableFloatStateOf(0f) }
    var pullRefreshing by remember(activeTab.id) { mutableStateOf(false) }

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
                container.onRefreshTriggered = {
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
                            isDarkTheme = latestDark
                        )
                        if (latestSettings.javaScriptEnabled && siteOverride?.jsEnabled != false) {
                            pool.applyAudioDspToTab(tab.id, latestAudioConfig, evaluateNow = false)
                        }
                    }
                ) { wv ->
                    val seenCapturedUrls = java.util.Collections.synchronizedSet(HashSet<String>())
                    runCatching {
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(wv, true)
                    }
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
                                    onMediaPlayingChanged(tId, playing)
                                }
                            },
                            onTapTargetCapturedCallback = { tId, mainUrl, isTrap ->
                                pool.updateTapSnapshot(tId, mainUrl, isTrap)
                            },
                            onHiddenLinkDetectedCallback = { tId, hiddenUrl, mainUrl ->
                                wv.post {
                                    latestOnHiddenLinkRequested(tId, hiddenUrl, mainUrl)
                                }
                            },
                            onWebAudioHookCountChangedCallback = { tId, count ->
                                wv.post { latestOnWebAudioHookCountChanged(tId, count) }
                            }
                        ),
                        "AABrowseBridge"
                    )
                    wv.addJavascriptInterface(
                        ExtensionJsBridge(
                            context = container.context.applicationContext,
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

                    wv.webViewClient = createBrowserWebViewClient(
                        tabId = tab.id,
                        wv = wv,
                        pool = pool,
                        adBlockEngine = adBlockEngine,
                        seenCapturedUrls = seenCapturedUrls,
                        getSettings = { latestSettings },
                        getAudioEffectConfig = { latestAudioConfig },
                        getCustomRules = { latestCustomRules },
                        getSiteSettings = { latestSiteSettings },
                        getCosmeticRules = { latestCosmeticRules },
                        getUserscripts = { latestUserscripts },
                        getExtensions = { latestExtensions },
                        getExtDnrPatterns = { latestExtDnrPatterns },
                        getTab = { latestTab },
                        onPageStarted = onPageStarted,
                        onPageFinished = onPageFinished,
                        onRequestBlocked = onRequestBlocked,
                        onResourceCaptured = onResourceCaptured,
                        onBulkMediaDiscovered = onBulkMediaDiscovered,
                        onHiddenLinkRequested = { tId, hidden, main ->
                            latestOnHiddenLinkRequested(tId, hidden, main)
                        },
                        onPageLoadError = { tId, err -> latestOnPageLoadError(tId, err) },
                        onMediaPlayingChanged = onMediaPlayingChanged,
                        onWebAudioHookCountChanged = { tId, count ->
                            wv.post { latestOnWebAudioHookCountChanged(tId, count) }
                        },
                        onRenderProcessCrashed = onRenderProcessCrashed
                    )

                    wv.webChromeClient = createBrowserWebChromeClient(
                        tabId = tab.id,
                        pool = pool,
                        onProgressChanged = onProgressChanged,
                        onNavigationChanged = onNavigationChanged,
                        onReceivedTitle = onReceivedTitle,
                        onReceivedIcon = onReceivedIcon,
                        onShowFullscreenView = onShowFullscreenView,
                        onHideFullscreenView = onHideFullscreenView,
                        onOpenUrlInNewTab = { url -> latestOnOpenUrlInNewTab(url) },
                        onHiddenLinkRequested = { tId, hidden, main ->
                            latestOnHiddenLinkRequested(tId, hidden, main)
                        }
                    )
                }

                applyWebSettingsIfChanged(
                    pool = pool,
                    tabId = tab.id,
                    webView = webView,
                    settings = latestSettings,
                    siteOverride = siteOverride,
                    isIncognito = tab.isIncognito,
                    isDesktopMode = tab.isDesktopMode,
                    isDarkTheme = latestDark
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
