package com.example.adblock

import android.webkit.WebResourceResponse
import com.example.data.local.CustomAdRuleEntity
import java.io.ByteArrayInputStream
import java.util.Locale

data class BlockedRequestLog(
    val host: String,
    val url: String,
    val reason: String,
    val timestamp: Long = System.currentTimeMillis()
)

internal data class ParsedUrlParts(
    val scheme: String,
    val host: String,
    val path: String,
    val query: String?
)

internal fun parseUrlParts(rawUrl: String): ParsedUrlParts? {
    val trimmed = rawUrl.trim()
    val schemeSep = trimmed.indexOf("://")
    if (schemeSep <= 0) return null
    val scheme = trimmed.substring(0, schemeSep).lowercase(Locale.ROOT)
    val afterScheme = trimmed.substring(schemeSep + 3)

    val authEnd = afterScheme.indexOfAny(charArrayOf('/', '?', '#'))
    val authority = if (authEnd >= 0) afterScheme.substring(0, authEnd) else afterScheme
    val rest = if (authEnd >= 0) afterScheme.substring(authEnd) else ""

    val hostPort = authority.substringAfterLast('@')
    val host = if (hostPort.startsWith("[")) {
        hostPort.substringBefore(']') + "]"
    } else {
        hostPort.substringBefore(':')
    }.lowercase(Locale.ROOT)

    val noFrag = rest.substringBefore('#')
    val qIdx = noFrag.indexOf('?')
    val path = (if (qIdx >= 0) noFrag.substring(0, qIdx) else noFrag).ifEmpty { "/" }
    val query = if (qIdx >= 0 && qIdx + 1 < noFrag.length) noFrag.substring(qIdx + 1) else null

    return ParsedUrlParts(
        scheme = scheme,
        host = host,
        path = path,
        query = query
    )
}

class AdBlockEngine {

    private val emptyBytes = ByteArray(0)
    private val emptyJsBytes = "/* blocked */".toByteArray()
    private val emptyJsonBytes = "{}".toByteArray()

    internal data class EmptyResponseSpec(
        val mimeType: String,
        val bytes: ByteArray,
        val headers: Map<String, String>
    )

    internal fun buildEmptyResponseSpec(
        requestUrl: String = "",
        originHeader: String? = null
    ): EmptyResponseSpec {
        val cleanUrl = requestUrl.lowercase(Locale.ROOT).substringBefore('?').substringBefore('#')
        val (mime, bytes) = when {
            cleanUrl.endsWith(".js") || cleanUrl.endsWith(".mjs") -> "application/javascript" to emptyJsBytes
            cleanUrl.endsWith(".json") || cleanUrl.contains("/api/") || cleanUrl.contains("/pagead/") ->
                "application/json" to emptyJsonBytes
            cleanUrl.endsWith(".css") -> "text/css" to emptyBytes
            else -> "text/plain" to emptyBytes
        }
        val cleanOrigin = originHeader?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
        val headers = buildMap {
            put("Access-Control-Allow-Origin", cleanOrigin ?: "*")
            put("Access-Control-Allow-Methods", "GET, POST, HEAD, OPTIONS")
            put("Access-Control-Allow-Headers", "*")
            if (cleanOrigin != null) {
                put("Access-Control-Allow-Credentials", "true")
            }
        }
        return EmptyResponseSpec(mimeType = mime, bytes = bytes, headers = headers)
    }

    fun createEmptyResponse(
        requestUrl: String = "",
        originHeader: String? = null
    ): WebResourceResponse {
        val spec = buildEmptyResponseSpec(requestUrl, originHeader)
        return WebResourceResponse(
            spec.mimeType,
            "utf-8",
            200,
            "OK",
            spec.headers,
            ByteArrayInputStream(spec.bytes)
        )
    }

    fun shouldBlock(
        requestUrl: String,
        pageHost: String?,
        adBlockEnabled: Boolean,
        allowlistedHosts: Set<String>,
        customRules: List<CustomAdRuleEntity> = emptyList(),
        extraBlockedPatterns: List<String> = emptyList()
    ): String? {
        if (!adBlockEnabled && extraBlockedPatterns.isEmpty()) return null

        val parts = parseUrlParts(requestUrl) ?: return null
        if (parts.scheme != "http" && parts.scheme != "https") return null

        val reqHost = parts.host.removePrefix("www.")
        if (reqHost.isBlank()) return null
        if (reqHost == "googlevideo.com" || reqHost.endsWith(".googlevideo.com")) return null
        if (reqHost == "challenges.cloudflare.com" ||
            reqHost == "cloudflare.com" ||
            reqHost.endsWith(".cloudflare.com") ||
            reqHost == "cloudflareinsights.com" ||
            reqHost == "cloudflare-dns.com" ||
            reqHost == "one.one.one.one" ||
            parts.path.startsWith("/cdn-cgi/", ignoreCase = true)
        ) {
            return null
        }
        val normalizedPageHost = pageHost?.lowercase(Locale.ROOT)?.removePrefix("www.")

        if (normalizedPageHost != null && allowlistedHosts.any {
                normalizedPageHost == it || normalizedPageHost.endsWith(".$it")
            }
        ) {
            return null
        }

        val lowerUrl = requestUrl.lowercase(Locale.ROOT)

        // Check extension declarative_net_request block patterns
        if (normalizedPageHost != reqHost) {
            for (pat in extraBlockedPatterns) {
                if (reqHost == pat || reqHost.endsWith(".$pat") || lowerUrl.contains(pat)) {
                    return "Extension filter ($pat)"
                }
            }
        }

        if (!adBlockEnabled) return null

        // Custom whitelist rules override block rules
        val customWhitelist = customRules.filter { it.isWhitelist }
        if (customWhitelist.any { reqHost.contains(it.pattern) || lowerUrl.contains(it.pattern) }) {
            return null
        }

        // Custom user-defined block rules
        val customBlocks = customRules.filterNot { it.isWhitelist }
        for (rule in customBlocks) {
            if (rule.pattern.isNotBlank() &&
                (reqHost == rule.pattern || reqHost.endsWith(".${rule.pattern}") || lowerUrl.contains(rule.pattern))
            ) {
                return "Custom filter (${rule.pattern})"
            }
        }

        // Never block the top-level document host itself if user explicitly navigated there
        if (normalizedPageHost != null && reqHost == normalizedPageHost) {
            val path = parts.path.lowercase(Locale.ROOT)
            if (SUSPICIOUS_FIRST_PARTY_PATHS.any { path.contains(it) }) {
                return "First-party ad/tracker path"
            }
            return null
        }

        if (isHostBlocked(reqHost)) {
            return "Blocked ad/tracker domain"
        }

        for (pattern in THIRD_PARTY_URL_PATTERNS) {
            if (lowerUrl.contains(pattern)) {
                return "Matched ad pattern ($pattern)"
            }
        }

        return null
    }

    private fun isHostBlocked(host: String): Boolean {
        if (BLOCKED_HOSTS.contains(host)) return true
        var dotIndex = host.indexOf('.')
        while (dotIndex != -1 && dotIndex < host.length - 1) {
            val parent = host.substring(dotIndex + 1)
            if (BLOCKED_HOSTS.contains(parent)) return true
            dotIndex = host.indexOf('.', dotIndex + 1)
        }
        return false
    }

    fun buildCosmeticFilterScript(extraSelectors: List<String>): String {
        val allSelectors = DEFAULT_COSMETIC_SELECTORS + extraSelectors
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.contains("{") && !it.contains("}") }
        val escaped = allSelectors.joinToString(",") {
            it.replace("\\", "\\\\").replace("'", "\\'")
        }
        return """
            (function() {
                var existing = document.getElementById('aa-browse-adblock-css');
                if (existing) existing.remove();
                var style = document.createElement('style');
                style.id = 'aa-browse-adblock-css';
                style.textContent = '$escaped { display: none !important; visibility: hidden !important; height: 0 !important; min-height: 0 !important; }';
                (document.head || document.documentElement).appendChild(style);
            })();
        """.trimIndent()
    }

    val cosmeticFilterScript: String by lazy { buildCosmeticFilterScript(emptyList()) }

    val defaultHostCount: Int get() = BLOCKED_HOSTS.size

    companion object {
        private val DEFAULT_COSMETIC_SELECTORS = listOf(
            "ins.adsbygoogle",
            "iframe[src*=\"doubleclick.net\"]",
            "iframe[src*=\"googlesyndication\"]",
            "iframe[src*=\"amazon-adsystem\"]",
            "iframe[id^=\"google_ads_iframe\"]",
            "div[id^=\"div-gpt-ad\"]",
            "div[data-google-query-id]",
            "div[aria-label=\"Advertisement\"]",
            "aside[aria-label=\"Advertisement\"]",
            "[class*=\"sponsored-banner\"]",
            "[class*=\"ad-leaderboard\"]",
            "[class*=\"ad-container\"]:not(main):not(article)",
            "[id*=\"ad_banner\"]",
            "[id*=\"taboola-\"]",
            "[id*=\"outbrain_widget\"]"
        )

        private val SUSPICIOUS_FIRST_PARTY_PATHS = listOf(
            "/pagead/",
            "/adserver/",
            "/pixel.gif",
            "/collect?v="
        )

        private val THIRD_PARTY_URL_PATTERNS = listOf(
            "/pagead/",
            "/adserver",
            "/adservice",
            "/ads/js/",
            "/prebid",
            "gpt.js",
            "pubads_impl",
            "fbevents.js",
            "gtm.js?id=",
            "analytics.js",
            "popunder",
            "bannerad"
        )

        private val BLOCKED_HOSTS = hashSetOf(
            "doubleclick.net", "g.doubleclick.net", "ad.doubleclick.net", "stats.g.doubleclick.net",
            "googlesyndication.com", "pagead2.googlesyndication.com", "tpc.googlesyndication.com",
            "googleadservices.com", "www.googleadservices.com", "google-analytics.com",
            "ssl.google-analytics.com", "www.google-analytics.com", "googletagmanager.com",
            "www.googletagmanager.com", "googletagservices.com", "adservice.google.com",
            "fundingchoicesmessages.google.com", "amazon-adsystem.com", "aax.amazon-adsystem.com",
            "c.amazon-adsystem.com", "s.amazon-adsystem.com", "adnxs.com", "ib.adnxs.com",
            "acdn.adnxs.com", "rubiconproject.com", "fastlane.rubiconproject.com", "pubmatic.com",
            "ads.pubmatic.com", "openx.net", "rtb.openx.net", "criteo.com", "criteo.net",
            "bidder.criteo.com", "static.criteo.net", "taboola.com", "cdn.taboola.com",
            "trc.taboola.com", "outbrain.com", "widgets.outbrain.com", "scorecardresearch.com",
            "sb.scorecardresearch.com", "quantserve.com", "pixel.quantserve.com", "moatads.com",
            "z.moatads.com", "casalemedia.com", "adsrvr.org", "match.adsrvr.org",
            "insight.adsrvr.org", "adform.net", "track.adform.net", "smartadserver.com",
            "indexww.com", "3lift.com", "sharethrough.com", "spotxchange.com", "bidswitch.net",
            "demdex.net", "dpm.demdex.net", "omtrdc.net", "2o7.net", "krxd.net", "bluekai.com",
            "exelator.com", "rlcdn.com", "tapad.com", "liveramp.com", "adsymptotic.com",
            "agkn.com", "mathtag.com", "media.net", "contextual.media.net", "revcontent.com",
            "mgid.com", "zedo.com", "adtechus.com", "advertising.com", "admob.com",
            "app-measurement.com", "crashlytics.com", "branch.io", "app.link", "adjust.com",
            "app.adjust.com", "appsflyer.com", "t.appsflyer.com", "kochava.com", "singular.net",
            "flurry.com", "mixpanel.com", "api.mixpanel.com", "cdn.mxpnl.com", "segment.io",
            "segment.com", "api.segment.io", "cdn.segment.com", "amplitude.com", "api.amplitude.com",
            "hotjar.com", "static.hotjar.com", "script.hotjar.com", "fullstory.com",
            "rs.fullstory.com", "mouseflow.com", "crazyegg.com", "clarity.ms", "mc.yandex.ru",
            "an.yandex.ru", "connect.facebook.net", "pixel.facebook.com", "ads-twitter.com",
            "static.ads-twitter.com", "analytics.twitter.com", "ads.linkedin.com",
            "px.ads.linkedin.com", "snap.licdn.com", "analytics.tiktok.com",
            "business-api.tiktok.com", "sc-static.net", "tr.snapchat.com", "ct.pinterest.com",
            "ads.reddit.com", "alb.reddit.com", "events.redditmedia.com", "chartbeat.com",
            "static.chartbeat.com", "ping.chartbeat.net", "newrelic.com", "bam.nr-data.net",
            "js-agent.newrelic.com", "sentry.io", "bugsnag.com", "heapanalytics.com", "pendo.io",
            "intercom.io", "adcolony.com", "unityads.unity3d.com", "applovin.com", "d.applovin.com",
            "chartboost.com", "vungle.com", "inmobi.com", "smaato.net", "mopub.com", "fyber.com",
            "ironsrc.com", "adroll.com", "s.adroll.com", "buysellads.com", "srv.buysellads.com",
            "carbonads.com", "cdn.carbonads.com", "popads.net", "propellerads.com", "exoclick.com",
            "juicyads.com", "trafficjunky.net", "yieldmo.com", "teads.tv", "a.teads.tv",
            "kargo.com", "sovrn.com", "lijit.com", "triplelift.com", "gumgum.com",
            "undertone.com", "sekindo.com", "sonobi.com", "conversantmedia.com", "dotomi.com",
            "turn.com", "bidtheatre.com", "adkernel.com", "skimresources.com", "viglink.com",
            "narrativ.com", "permutive.com", "lotame.com", "crwdcntrl.net", "eyeota.net",
            "pippio.com", "id5-sync.com", "zeotap.com", "optimizely.com", "cdn.optimizely.com"
        )
    }
}
