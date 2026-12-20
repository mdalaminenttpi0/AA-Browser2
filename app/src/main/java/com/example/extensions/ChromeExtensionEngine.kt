package com.example.extensions

import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebResourceResponse
import com.example.adblock.parseUrlParts
import com.example.data.local.ExtensionEntity
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.util.Locale

data class ExtContentScript(
    val matches: List<String>,
    val excludeMatches: List<String>,
    val js: List<String>,
    val css: List<String>,
    val runAt: String,
    val allFrames: Boolean
)

/**
 * Shared storage & bridge helper for Chrome WebExtensions running in both page WebViews and popup WebViews.
 */
class ExtensionJsBridge(
    private val context: Context,
    private val onOpenTab: (String) -> Unit,
    private val onSendMessageToTab: (extId: String, messageJson: String) -> Unit,
    private val activeTabProvider: () -> Pair<String, String> // (url, title)
) {
    private fun prefs(extId: String) =
        context.getSharedPreferences("aa_ext_storage_$extId", Context.MODE_PRIVATE)

    @JavascriptInterface
    fun getStorage(extId: String, keysJson: String): String {
        val sp = prefs(extId)
        val result = JSONObject()
        val trimmed = keysJson.trim()
        if (trimmed.isEmpty() || trimmed == "null" || trimmed == "undefined") {
            sp.all.forEach { (k, v) ->
                result.put(k, parseStoredValue(v?.toString()))
            }
            return result.toString()
        }
        runCatching {
            when {
                trimmed.startsWith("[") -> {
                    val arr = JSONArray(trimmed)
                    for (i in 0 until arr.length()) {
                        val key = arr.optString(i)
                        if (sp.contains(key)) {
                            result.put(key, parseStoredValue(sp.getString(key, null)))
                        }
                    }
                }
                trimmed.startsWith("{") -> {
                    val defaults = JSONObject(trimmed)
                    val keys = defaults.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        if (sp.contains(key)) {
                            result.put(key, parseStoredValue(sp.getString(key, null)))
                        } else {
                            result.put(key, defaults.get(key))
                        }
                    }
                }
                else -> {
                    val key = trimmed.trim('"')
                    if (sp.contains(key)) {
                        result.put(key, parseStoredValue(sp.getString(key, null)))
                    }
                }
            }
        }
        return result.toString()
    }

    @JavascriptInterface
    fun setStorage(extId: String, dataJson: String) {
        runCatching {
            val obj = JSONObject(dataJson)
            val editor = prefs(extId).edit()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val raw = obj.get(key)
                editor.putString(key, JSONObject().put("v", raw).toString())
            }
            editor.apply()
        }
    }

    @JavascriptInterface
    fun removeStorage(extId: String, keysJson: String) {
        runCatching {
            val editor = prefs(extId).edit()
            val trimmed = keysJson.trim()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) editor.remove(arr.optString(i))
            } else {
                editor.remove(trimmed.trim('"'))
            }
            editor.apply()
        }
    }

    @JavascriptInterface
    fun clearStorage(extId: String) {
        prefs(extId).edit().clear().apply()
    }

    @JavascriptInterface
    fun getI18nMessage(installDir: String, messageName: String): String {
        val localesMap = ChromeExtensionEngine.loadLocalesMap(File(installDir))
        return localesMap[messageName] ?: ""
    }

    @JavascriptInterface
    fun getActiveTabJson(): String {
        val (url, title) = activeTabProvider()
        return JSONObject()
            .put("id", 1)
            .put("index", 0)
            .put("windowId", 1)
            .put("active", true)
            .put("url", url)
            .put("title", title)
            .toString()
    }

    @JavascriptInterface
    fun openTab(url: String) {
        if (url.isNotBlank()) {
            onOpenTab(url)
        }
    }

    @JavascriptInterface
    fun sendMessageToTab(extId: String, messageJson: String) {
        onSendMessageToTab(extId, messageJson)
    }

    private fun parseStoredValue(wrapper: String?): Any? {
        if (wrapper == null) return null
        return runCatching { JSONObject(wrapper).get("v") }.getOrNull()
    }
}

object ChromeExtensionEngine {

    fun extensionVirtualHost(extId: String): String =
        "ext-${extId.lowercase(Locale.ROOT)}.aabrowse.local"

    fun extensionVirtualBaseUrl(extId: String): String =
        "https://${extensionVirtualHost(extId)}/"

    fun parseContentScripts(json: String): List<ExtContentScript> {
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        ExtContentScript(
                            matches = obj.optJSONArray("matches").toStringList(),
                            excludeMatches = obj.optJSONArray("excludeMatches").toStringList(),
                            js = obj.optJSONArray("js").toStringList(),
                            css = obj.optJSONArray("css").toStringList(),
                            runAt = obj.optString("runAt", "document_idle"),
                            allFrames = obj.optBoolean("allFrames", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun matchesUrl(url: String, matches: List<String>, excludeMatches: List<String>): Boolean {
        if (url.startsWith("aa://") || url.startsWith("about:")) return false
        if (excludeMatches.any { matchChromePattern(url, it) }) return false
        return matches.any { matchChromePattern(url, it) }
    }

    fun matchChromePattern(url: String, pattern: String): Boolean {
        val p = pattern.trim()
        if (p == "<all_urls>") {
            return url.startsWith("http://", true) ||
                url.startsWith("https://", true) ||
                url.startsWith("file://", true)
        }
        val schemeSep = p.indexOf("://")
        if (schemeSep <= 0) return false
        val patScheme = p.substring(0, schemeSep).lowercase(Locale.ROOT)
        val rest = p.substring(schemeSep + 3)
        val pathStart = rest.indexOf('/')
        val patHost = if (pathStart >= 0) rest.substring(0, pathStart).lowercase(Locale.ROOT) else rest.lowercase(Locale.ROOT)
        val patPath = if (pathStart >= 0) rest.substring(pathStart) else "/*"

        val parts = parseUrlParts(url) ?: return false
        val urlScheme = parts.scheme
        val urlHost = parts.host
        val urlPath = parts.path + (parts.query?.let { "?$it" } ?: "")

        val schemeOk = when (patScheme) {
            "*" -> urlScheme == "http" || urlScheme == "https"
            else -> urlScheme == patScheme
        }
        if (!schemeOk) return false

        val hostOk = when {
            patHost == "*" -> true
            patHost.startsWith("*.") -> {
                val base = patHost.removePrefix("*.")
                urlHost == base || urlHost.endsWith(".$base")
            }
            else -> urlHost == patHost
        }
        if (!hostOk) return false

        val pathRegex = patPath.split("*").joinToString(".*") { Regex.escape(it) }
        return runCatching { Regex("^$pathRegex$").matches(urlPath) }.getOrDefault(false)
    }

    fun buildChromePolyfillScript(ext: ExtensionEntity): String {
        val extIdQuoted = JSONObject.quote(ext.id)
        val baseUrlQuoted = JSONObject.quote(extensionVirtualBaseUrl(ext.id))
        val installDirQuoted = JSONObject.quote(ext.installDir)
        val manifestJson = runCatching {
            val f = File(ext.installDir, "manifest.json")
            if (f.exists()) JSONObject(f.readText()).toString() else "{}"
        }.getOrDefault("{}")
        val localesJson = JSONObject(loadLocalesMap(File(ext.installDir))).toString()

        return """
            (function() {
                window.__aaExtChrome = window.__aaExtChrome || {};
                var extId = $extIdQuoted;
                if (window.__aaExtChrome[extId]) return;

                var baseUrl = $baseUrlQuoted;
                var installDir = $installDirQuoted;
                var manifestObj = $manifestJson;
                var localesObj = $localesJson;
                var msgListeners = [];
                var storageListeners = [];

                function resolvePromiseOrCallback(val, cb) {
                    if (typeof cb === 'function') {
                        try { cb(val); } catch(e) {}
                        return undefined;
                    }
                    return Promise.resolve(val);
                }

                function makeStorageArea(areaName) {
                    return {
                        get: function(keys, cb) {
                            var out = {};
                            try {
                                if (window.AABrowseExtBridge) {
                                    var keyStr = (keys === undefined || keys === null) ? 'null' : JSON.stringify(keys);
                                    out = JSON.parse(window.AABrowseExtBridge.getStorage(extId, keyStr) || '{}');
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(out, cb);
                        },
                        set: function(items, cb) {
                            try {
                                if (window.AABrowseExtBridge && items) {
                                    window.AABrowseExtBridge.setStorage(extId, JSON.stringify(items));
                                    var changes = {};
                                    Object.keys(items).forEach(function(k) {
                                        changes[k] = { newValue: items[k] };
                                    });
                                    storageListeners.forEach(function(fn) {
                                        try { fn(changes, areaName); } catch(e) {}
                                    });
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(undefined, cb);
                        },
                        remove: function(keys, cb) {
                            try {
                                if (window.AABrowseExtBridge && keys) {
                                    window.AABrowseExtBridge.removeStorage(extId, JSON.stringify(keys));
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(undefined, cb);
                        },
                        clear: function(cb) {
                            try {
                                if (window.AABrowseExtBridge) {
                                    window.AABrowseExtBridge.clearStorage(extId);
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback(undefined, cb);
                        }
                    };
                }

                var chromeApi = {
                    runtime: {
                        id: extId,
                        lastError: null,
                        getManifest: function() { return manifestObj; },
                        getURL: function(path) {
                            var clean = String(path || '').replace(/^\/+/, '');
                            return baseUrl + clean;
                        },
                        sendMessage: function(message, optionsOrCb, maybeCb) {
                            var cb = typeof optionsOrCb === 'function' ? optionsOrCb : maybeCb;
                            msgListeners.forEach(function(fn) {
                                try {
                                    fn(message, { id: extId }, function(resp) {
                                        if (typeof cb === 'function') cb(resp);
                                    });
                                } catch (e) {}
                            });
                            return typeof cb === 'function' ? undefined : Promise.resolve(undefined);
                        },
                        onMessage: {
                            addListener: function(fn) { if (typeof fn === 'function') msgListeners.push(fn); },
                            removeListener: function(fn) { msgListeners = msgListeners.filter(function(f){ return f !== fn; }); },
                            hasListener: function(fn) { return msgListeners.indexOf(fn) !== -1; }
                        },
                        onInstalled: { addListener: function() {} },
                        onConnect: { addListener: function() {} },
                        connect: function() {
                            return { postMessage: function(){}, onMessage: { addListener: function(){} }, onDisconnect: { addListener: function(){} }, disconnect: function(){} };
                        }
                    },
                    extension: {
                        getURL: function(path) {
                            var clean = String(path || '').replace(/^\/+/, '');
                            return baseUrl + clean;
                        }
                    },
                    storage: {
                        local: makeStorageArea('local'),
                        sync: makeStorageArea('sync'),
                        session: makeStorageArea('session'),
                        onChanged: {
                            addListener: function(fn) { if (typeof fn === 'function') storageListeners.push(fn); },
                            removeListener: function(fn) { storageListeners = storageListeners.filter(function(f){ return f !== fn; }); }
                        }
                    },
                    i18n: {
                        getUILanguage: function() { return navigator.language || 'en'; },
                        getMessage: function(name, subs) {
                            var msg = localesObj[name] || '';
                            if (!msg && window.AABrowseExtBridge) {
                                msg = window.AABrowseExtBridge.getI18nMessage(installDir, name) || '';
                            }
                            if (Array.isArray(subs)) {
                                subs.forEach(function(s, idx) {
                                    msg = msg.replace('$' + (idx + 1), String(s));
                                });
                            }
                            return msg || name;
                        }
                    },
                    tabs: {
                        query: function(queryInfo, cb) {
                            var tab = { id: 1, index: 0, active: true, url: location.href, title: document.title };
                            try {
                                if (window.AABrowseExtBridge) {
                                    tab = JSON.parse(window.AABrowseExtBridge.getActiveTabJson());
                                }
                            } catch (e) {}
                            return resolvePromiseOrCallback([tab], cb);
                        },
                        create: function(props, cb) {
                            if (props && props.url && window.AABrowseExtBridge) {
                                window.AABrowseExtBridge.openTab(props.url);
                            }
                            return resolvePromiseOrCallback({ id: 2, url: props ? props.url : '' }, cb);
                        },
                        sendMessage: function(tabId, message, optionsOrCb, maybeCb) {
                            var cb = typeof optionsOrCb === 'function' ? optionsOrCb : maybeCb;
                            try {
                                if (window.AABrowseExtBridge) {
                                    window.AABrowseExtBridge.sendMessageToTab(extId, JSON.stringify(message));
                                }
                            } catch (e) {}
                            msgListeners.forEach(function(fn) {
                                try { fn(message, { id: extId, tab: { id: tabId } }, function(r){ if (cb) cb(r); }); } catch(e) {}
                            });
                            return typeof cb === 'function' ? undefined : Promise.resolve(undefined);
                        },
                        reload: function(tabId, props, cb) {
                            return resolvePromiseOrCallback(undefined, typeof tabId === 'function' ? tabId : (typeof props === 'function' ? props : cb));
                        },
                        update: function(tabId, updateProps, cb) {
                            var props = (typeof tabId === 'object') ? tabId : updateProps;
                            var callback = (typeof tabId === 'function') ? tabId : ((typeof updateProps === 'function') ? updateProps : cb);
                            if (props && props.url && window.AABrowseExtBridge) {
                                window.AABrowseExtBridge.openTab(props.url);
                            }
                            return resolvePromiseOrCallback({ id: 1, url: props ? props.url : '' }, callback);
                        },
                        onUpdated: { addListener: function() {} },
                        onActivated: { addListener: function() {} }
                    },
                    action: {
                        setBadgeText: function() {},
                        setBadgeBackgroundColor: function() {},
                        setIcon: function() {}
                    },
                    browserAction: {
                        setBadgeText: function() {},
                        setBadgeBackgroundColor: function() {},
                        setIcon: function() {}
                    },
                    permissions: {
                        contains: function(p, cb) { return resolvePromiseOrCallback(true, cb); },
                        request: function(p, cb) { return resolvePromiseOrCallback(true, cb); }
                    }
                };

                window.__aaExtChrome[extId] = chromeApi;
                window.__aaExtMsgDispatchers = window.__aaExtMsgDispatchers || {};
                window.__aaExtMsgDispatchers[extId] = function(msgJson) {
                    try {
                        var parsed = JSON.parse(msgJson);
                        msgListeners.forEach(function(fn) {
                            try { fn(parsed, { id: extId }, function() {}); } catch (e) {}
                        });
                    } catch (e) {}
                };
                window.__aaExtDispatchMessage = function(targetId, msgJson) {
                    var fn = window.__aaExtMsgDispatchers && window.__aaExtMsgDispatchers[targetId];
                    if (fn) fn(msgJson);
                };
            })();
        """.trimIndent()
    }

    fun buildInjectionPayloadForPage(
        ext: ExtensionEntity,
        pageUrl: String,
        targetRunAt: String
    ): String? {
        val scripts = parseContentScripts(ext.contentScriptsJson)
        val matching = scripts.filter { cs ->
            cs.runAt == targetRunAt && matchesUrl(pageUrl, cs.matches, cs.excludeMatches)
        }
        if (matching.isEmpty()) return null

        val installDir = File(ext.installDir)
        if (!installDir.exists()) return null

        val sb = StringBuilder()
        sb.append(buildChromePolyfillScript(ext)).append("\n")

        matching.forEachIndexed { idx, cs ->
            cs.css.forEach { cssPath ->
                val f = resolveSafeFile(installDir, cssPath)
                if (f != null && f.exists()) {
                    val cssText = runCatching { f.readText() }.getOrNull()
                    if (!cssText.isNullOrBlank()) {
                        val quotedCss = JSONObject.quote(cssText)
                        val styleId = JSONObject.quote("aa-ext-css-${ext.id}-$idx-${cssPath.hashCode()}")
                        sb.append(
                            """
                            (function() {
                                var id = $styleId;
                                var el = document.getElementById(id);
                                if (!el) {
                                    el = document.createElement('style');
                                    el.id = id;
                                    (document.head || document.documentElement).appendChild(el);
                                }
                                el.textContent = $quotedCss;
                            })();
                            """.trimIndent()
                        ).append("\n")
                    }
                }
            }

            cs.js.forEach { jsPath ->
                val f = resolveSafeFile(installDir, jsPath)
                if (f != null && f.exists()) {
                    val jsText = runCatching { f.readText() }.getOrNull()
                    if (!jsText.isNullOrBlank()) {
                        val extIdQuoted = JSONObject.quote(ext.id)
                        sb.append(
                            """
                            (function(chrome, browser) {
                                try {
                                    $jsText
                                } catch (__aaExtErr) {
                                    console.warn('AA Extension [' + $extIdQuoted + '] error:', __aaExtErr);
                                }
                            })(window.__aaExtChrome[$extIdQuoted], window.__aaExtChrome[$extIdQuoted]);
                            """.trimIndent()
                        ).append("\n")
                    }
                }
            }
        }
        return sb.toString()
    }

    fun interceptExtensionAssetRequest(ext: ExtensionEntity, requestUrl: String): WebResourceResponse? {
        val parts = parseUrlParts(requestUrl) ?: return null
        if (parts.host != extensionVirtualHost(ext.id)) return null

        val relPath = parts.path.trimStart('/')
            .let { if (it.isEmpty()) ext.popupPath ?: "index.html" else it }
        val file = resolveSafeFile(File(ext.installDir), relPath) ?: return null
        if (!file.exists() || !file.isFile) {
            return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }

        val mime = guessMimeType(file.name)
        val headers = mapOf(
            "Access-Control-Allow-Origin" to "*",
            "Cache-Control" to "no-cache"
        )
        if (mime == "text/html") {
            val rawHtml = runCatching { file.readText() }.getOrNull()
            if (rawHtml != null) {
                val polyfill = buildChromePolyfillScript(ext)
                val extIdQ = JSONObject.quote(ext.id)
                val bootstrapTag = "<script>\n$polyfill\nwindow.chrome = window.__aaExtChrome[$extIdQ];\nwindow.browser = window.chrome;\n</script>"
                val headMatch = Regex("(?i)<head[^>]*>").find(rawHtml)
                val injectedHtml = if (headMatch != null) {
                    val idx = headMatch.range.last + 1
                    rawHtml.substring(0, idx) + bootstrapTag + rawHtml.substring(idx)
                } else {
                    bootstrapTag + rawHtml
                }
                return WebResourceResponse(
                    mime,
                    "utf-8",
                    200,
                    "OK",
                    headers,
                    ByteArrayInputStream(injectedHtml.toByteArray(Charsets.UTF_8))
                )
            }
        }
        return WebResourceResponse(mime, "utf-8", 200, "OK", headers, FileInputStream(file))
    }

    fun loadLocalesMap(installDir: File): Map<String, String> {
        val manifestFile = File(installDir, "manifest.json")
        val defaultLocale = runCatching {
            if (manifestFile.exists()) JSONObject(manifestFile.readText()).optString("default_locale", "en")
            else "en"
        }.getOrDefault("en")

        val candidates = listOf(
            File(installDir, "_locales/$defaultLocale/messages.json"),
            File(installDir, "_locales/en/messages.json"),
            File(installDir, "_locales/en_US/messages.json")
        )
        val msgFile = candidates.firstOrNull { it.exists() }
            ?: File(installDir, "_locales").listFiles()?.firstOrNull { File(it, "messages.json").exists() }
                ?.let { File(it, "messages.json") }
            ?: return emptyMap()

        return runCatching {
            val obj = JSONObject(msgFile.readText())
            val map = mutableMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val msg = obj.optJSONObject(key)?.optString("message") ?: continue
                map[key] = msg
            }
            map
        }.getOrDefault(emptyMap())
    }

    fun resolveSafeFile(rootDir: File, relativePath: String): File? {
        val clean = relativePath.trimStart('/').replace('\\', '/')
        val candidate = File(rootDir, clean)
        return runCatching {
            val rootCanon = rootDir.canonicalPath + File.separator
            val candCanon = candidate.canonicalPath
            if (candCanon.startsWith(rootCanon) || candCanon == rootDir.canonicalPath) candidate else null
        }.getOrNull()
    }

    private fun guessMimeType(fileName: String): String {
        val lower = fileName.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".html") || lower.endsWith(".htm") -> "text/html"
            lower.endsWith(".js") || lower.endsWith(".mjs") -> "application/javascript"
            lower.endsWith(".css") -> "text/css"
            lower.endsWith(".json") -> "application/json"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".svg") -> "image/svg+xml"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".woff2") -> "font/woff2"
            lower.endsWith(".woff") -> "font/woff"
            lower.endsWith(".wasm") -> "application/wasm"
            else -> "application/octet-stream"
        }
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                val v = optString(i)
                if (v.isNotBlank()) add(v)
            }
        }
    }
}
