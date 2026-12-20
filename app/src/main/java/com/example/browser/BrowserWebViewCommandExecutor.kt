package com.example.browser

import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import org.json.JSONArray
import org.json.JSONObject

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
            pool.markDirectLoadUrl(cmd.tabId, cmd.url)
            it.loadUrl(cmd.url)
        }
        is WebViewCommand.LoadUrlBypassHiddenGuard -> pool.get(cmd.tabId)?.let {
            pool.markDirectLoadUrl(cmd.tabId, cmd.url)
            it.loadUrl(cmd.url)
        }
        is WebViewCommand.GoBack -> pool.get(cmd.tabId)?.let { if (it.canGoBack()) it.goBack() }
        is WebViewCommand.GoForward -> pool.get(cmd.tabId)?.let { if (it.canGoForward()) it.goForward() }
        is WebViewCommand.Reload -> pool.get(cmd.tabId)?.reload()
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
        is WebViewCommand.ApplyAudioDsp -> {
            pool.applyAudioDspToAll(cmd.config)
        }
        is WebViewCommand.ApplyDesktopModeAndReload -> {
            pool.get(cmd.tabId)?.let { wv ->
                applyUserAgentAndHints(wv.context, wv.settings, cmd.desktopMode)
                pool.getAppliedConfig(cmd.tabId)?.let { prev ->
                    pool.setAppliedConfig(cmd.tabId, prev.copy(isDesktopMode = cmd.desktopMode))
                }
                val currentUrl = wv.url.orEmpty()
                if (cmd.targetUrl.isNotBlank() &&
                    cmd.targetUrl != HOME_URL &&
                    (cmd.targetUrl != currentUrl || currentUrl.startsWith("chrome-error://"))
                ) {
                    pool.markDirectLoadUrl(cmd.tabId, cmd.targetUrl)
                    wv.loadUrl(cmd.targetUrl)
                } else {
                    wv.reload()
                }
            }
        }
    }
}

internal fun matchesUrlPattern(url: String, pattern: String): Boolean {
    val clean = pattern.trim()
    if (clean.isEmpty() || clean == "*") return true
    val regexStr = clean.split("*").joinToString(".*") { Regex.escape(it) }
    return runCatching { Regex(regexStr, RegexOption.IGNORE_CASE).containsMatchIn(url) }.getOrDefault(false)
}

internal fun decodeJsString(raw: String?): String {
    if (raw.isNullOrBlank() || raw == "null") return ""
    return runCatching { JSONObject("{\"v\":$raw}").getString("v") }.getOrDefault(raw.trim('"'))
}

internal fun parseReaderJson(jsonStr: String, fallbackUrl: String): ReaderArticle {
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

internal fun parseDiscoveredMedia(raw: String?): List<CapturedResource> {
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
