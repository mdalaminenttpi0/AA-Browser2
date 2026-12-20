package com.example.ui.screens

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import com.example.audio.AudioEffectConfig
import com.example.audio.WebAudioDspScript
import com.example.browser.BijoyUnicodeConverter
import com.example.browser.HtmlConsoleEntry
import com.example.browser.HtmlConsoleLevel
import com.example.browser.HtmlPreviewUtils

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun HtmlWebViewPane(
    html: String,
    baseUrl: String?,
    desktopViewport: Boolean,
    jsEnabled: Boolean,
    reloadTick: Int,
    audioEffectConfig: AudioEffectConfig = AudioEffectConfig(enabled = true),
    onTitleChanged: (String) -> Unit,
    onConsoleEntry: (HtmlConsoleEntry) -> Unit,
    onReloadStarted: () -> Unit,
    onOpenExternalLink: (String) -> Unit,
    onFindMatchesUpdated: (Int, Int) -> Unit,
    onWebViewAvailable: (WebView?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var lastLoadedSignature by remember { mutableStateOf<String?>(null) }
    val latestBaseUrl by rememberUpdatedState(baseUrl)
    val latestOnTitleChanged by rememberUpdatedState(onTitleChanged)
    val latestOnConsoleEntry by rememberUpdatedState(onConsoleEntry)
    val latestOnOpenExternalLink by rememberUpdatedState(onOpenExternalLink)
    val latestOnFindMatchesUpdated by rememberUpdatedState(onFindMatchesUpdated)
    val latestJsEnabled by rememberUpdatedState(jsEnabled)
    val latestAudioConfig by rememberUpdatedState(audioEffectConfig)
    val latestOnWebViewAvailable by rememberUpdatedState(onWebViewAvailable)

    val webView = remember(context) {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setFindListener { activeMatchOrdinal, numberOfMatches, isDoneCounting ->
                if (isDoneCounting) {
                    latestOnFindMatchesUpdated(activeMatchOrdinal, numberOfMatches)
                }
            }
            settings.apply {
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                domStorageEnabled = false
                builtInZoomControls = true
                displayZoomControls = false
                setSupportZoom(true)
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    if (latestJsEnabled) {
                        view?.evaluateJavascript(BijoyUnicodeConverter.BIJOY_WEB_DOM_CONVERTER_JS, null)
                        view?.evaluateJavascript(WebAudioDspScript.buildApplyConfigJs(latestAudioConfig), null)
                    }
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val target = request?.url?.toString().orEmpty()
                    if (target.startsWith("http://", ignoreCase = true) ||
                        target.startsWith("https://", ignoreCase = true)
                    ) {
                        val sanitizedBase = HtmlPreviewUtils.sanitizePreviewBaseUrl(latestBaseUrl)
                        if (target != sanitizedBase && !target.startsWith(HtmlPreviewUtils.DEFAULT_BASE_URL)) {
                            latestOnOpenExternalLink(target)
                            return true
                        }
                    }
                    // Block file://, intent://, etc. inside sandboxed HTML preview
                    return !target.startsWith("about:", ignoreCase = true) &&
                        !target.startsWith("data:", ignoreCase = true)
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView?, title: String?) {
                    val clean = title?.trim().orEmpty()
                    if (clean.isNotEmpty() && clean != "about:blank" && !clean.startsWith("preview.local")) {
                        latestOnTitleChanged(clean)
                    }
                }

                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                    if (consoleMessage == null) return false
                    val lvl = when (consoleMessage.messageLevel()) {
                        ConsoleMessage.MessageLevel.ERROR -> HtmlConsoleLevel.ERROR
                        ConsoleMessage.MessageLevel.WARNING -> HtmlConsoleLevel.WARN
                        else -> HtmlConsoleLevel.LOG
                    }
                    latestOnConsoleEntry(
                        HtmlConsoleEntry(
                            level = lvl,
                            message = consoleMessage.message().orEmpty(),
                            lineNumber = consoleMessage.lineNumber()
                        )
                    )
                    return true
                }
            }
        }
    }

    DisposableEffect(webView) {
        latestOnWebViewAvailable(webView)
        onDispose {
            latestOnWebViewAvailable(null)
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.onPause()
            webView.loadUrl("about:blank")
            webView.removeAllViews()
            webView.destroy()
        }
    }

    LaunchedEffect(webView, html, baseUrl, desktopViewport, jsEnabled, reloadTick) {
        val signature = "${html.hashCode()}|$baseUrl|$desktopViewport|$jsEnabled|$reloadTick|${html.length}"
        if (lastLoadedSignature != signature) {
            lastLoadedSignature = signature
            onReloadStarted()
            webView.settings.apply {
                javaScriptEnabled = jsEnabled
                useWideViewPort = desktopViewport
                loadWithOverviewMode = desktopViewport
                userAgentString = if (desktopViewport) {
                    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                } else {
                    null
                }
            }
            webView.loadDataWithBaseURL(
                HtmlPreviewUtils.sanitizePreviewBaseUrl(baseUrl),
                HtmlPreviewUtils.normalizeForPreview(html),
                "text/html",
                "UTF-8",
                null
            )
        }
    }

    LaunchedEffect(webView, audioEffectConfig, jsEnabled) {
        if (jsEnabled) {
            webView.evaluateJavascript(WebAudioDspScript.buildApplyConfigJs(audioEffectConfig), null)
        }
    }

    AndroidView(
        factory = { webView },
        modifier = modifier
            .background(Color.White)
            .testTag("html_preview_webview")
    )
}
