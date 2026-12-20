package com.example.browser

import java.net.URI
import java.util.Locale

data class TapTargetSnapshot(
    val mainUrl: String? = null,
    val isTrap: Boolean = false,
    val capturedAtMs: Long = 0L
)

data class PendingHiddenLinkPrompt(
    val tabId: String,
    val hiddenUrl: String,
    val mainUrl: String? = null,
    val triggeredAtMs: Long = System.currentTimeMillis()
)

data class HiddenLinkEvaluation(
    val intercept: Boolean,
    val hiddenUrl: String,
    val mainUrl: String? = null
)

object HiddenLinkGuard {

    const val TAP_MATCH_WINDOW_MS = 2600L

    private val TWO_LABEL_PUBLIC_SUFFIXES = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk",
        "com.au", "net.au", "org.au", "edu.au",
        "co.jp", "ne.jp", "or.jp",
        "co.in", "net.in", "org.in",
        "com.bd", "net.bd", "org.bd", "edu.bd", "gov.bd",
        "com.br", "com.mx", "com.tr", "com.sg", "com.my",
        "co.kr", "co.nz", "co.za", "co.id", "com.pk"
    )

    fun isHttpOrHttps(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.trim().lowercase(Locale.ROOT)
        return lower.startsWith("http://") || lower.startsWith("https://")
    }

    fun extractHost(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val trimmed = url.trim()
        val parsed = runCatching { URI(trimmed).host }.getOrNull()
        val rawHost = parsed ?: runCatching {
            val noScheme = trimmed.substringAfter("://", missingDelimiterValue = "")
            if (noScheme.isBlank()) null
            else noScheme.substringBefore('/').substringBefore('?').substringBefore('#')
                .substringAfterLast('@').substringBefore(':')
        }.getOrNull()
        return rawHost?.trim()?.lowercase(Locale.ROOT)?.removePrefix("www.")?.takeIf { it.isNotBlank() }
    }

    fun registrableDomain(host: String?): String? {
        val clean = host?.trim()?.lowercase(Locale.ROOT)?.removePrefix("www.")?.takeIf { it.isNotBlank() }
            ?: return null
        if (clean.all { it.isDigit() || it == '.' } || clean.contains(':')) {
            return clean
        }
        val parts = clean.split('.').filter { it.isNotBlank() }
        if (parts.size <= 2) return clean
        val lastTwo = "${parts[parts.size - 2]}.${parts[parts.size - 1]}"
        return if (parts.size >= 3 && TWO_LABEL_PUBLIC_SUFFIXES.contains(lastTwo)) {
            "${parts[parts.size - 3]}.$lastTwo"
        } else {
            lastTwo
        }
    }

    fun sameSiteRegistrableDomain(hostA: String?, hostB: String?): Boolean {
        val regA = registrableDomain(hostA) ?: return false
        val regB = registrableDomain(hostB) ?: return false
        return regA == regB
    }

    fun normalizeUrlForMatch(url: String?): String? {
        if (!isHttpOrHttps(url)) return null
        val trimmed = url!!.trim()
        return runCatching {
            val uri = URI(trimmed)
            val scheme = (uri.scheme ?: "https").lowercase(Locale.ROOT)
            val host = (uri.rawAuthority ?: "")
                .lowercase(Locale.ROOT)
                .removePrefix("www.")
                .let { auth ->
                    when {
                        scheme == "http" && auth.endsWith(":80") -> auth.removeSuffix(":80")
                        scheme == "https" && auth.endsWith(":443") -> auth.removeSuffix(":443")
                        else -> auth
                    }
                }
            val path = (uri.rawPath ?: "").trimEnd('/').ifEmpty { "/" }
            val query = uri.rawQuery?.takeIf { it.isNotEmpty() }?.let { "?$it" } ?: ""
            "$scheme://$host$path$query"
        }.getOrElse {
            trimmed.substringBefore('#').trimEnd('/').lowercase(Locale.ROOT)
        }
    }

    fun urlsLooselyMatch(a: String?, b: String?): Boolean {
        val normA = normalizeUrlForMatch(a) ?: return false
        val normB = normalizeUrlForMatch(b) ?: return false
        if (normA == normB) return true
        // Handle tracking query addition when path & host stay identical and normA starts with normB
        val baseA = normA.substringBefore('?')
        val baseB = normB.substringBefore('?')
        if (baseA == baseB && (normA.startsWith(normB) || normB.startsWith(normA))) {
            return true
        }
        return false
    }

    fun evaluateHiddenNavigation(
        targetUrl: String,
        currentPageUrl: String?,
        isForMainFrame: Boolean,
        isRedirect: Boolean,
        hasGesture: Boolean,
        isBypassedDirectLoad: Boolean,
        tapSnapshot: TapTargetSnapshot?,
        nowMs: Long = System.currentTimeMillis(),
        tapWindowMs: Long = TAP_MATCH_WINDOW_MS
    ): HiddenLinkEvaluation {
        if (!isForMainFrame || isRedirect || isBypassedDirectLoad) {
            return HiddenLinkEvaluation(intercept = false, hiddenUrl = targetUrl)
        }
        if (!isHttpOrHttps(targetUrl) || isCloudflareVerificationUrl(targetUrl)) {
            return HiddenLinkEvaluation(intercept = false, hiddenUrl = targetUrl)
        }
        if (currentPageUrl.isNullOrBlank() ||
            !isHttpOrHttps(currentPageUrl) ||
            isCloudflareVerificationUrl(currentPageUrl)
        ) {
            return HiddenLinkEvaluation(intercept = false, hiddenUrl = targetUrl)
        }

        val recentTap = tapSnapshot?.takeIf {
            val delta = nowMs - it.capturedAtMs
            delta in 0L..tapWindowMs
        } ?: return HiddenLinkEvaluation(intercept = false, hiddenUrl = targetUrl)

        val validMainUrl = recentTap.mainUrl?.takeIf { isHttpOrHttps(it) }

        if (recentTap.isTrap) {
            val fallbackMain = validMainUrl?.takeUnless { urlsLooselyMatch(it, targetUrl) }
            return HiddenLinkEvaluation(
                intercept = true,
                hiddenUrl = targetUrl,
                mainUrl = fallbackMain
            )
        }

        if (validMainUrl != null) {
            return if (urlsLooselyMatch(targetUrl, validMainUrl)) {
                HiddenLinkEvaluation(intercept = false, hiddenUrl = targetUrl)
            } else {
                HiddenLinkEvaluation(
                    intercept = true,
                    hiddenUrl = targetUrl,
                    mainUrl = validMainUrl
                )
            }
        }

        // User tapped a non-link element (e.g., blank page area, div, video, button);
        // same-site routes remain allowed while unexpected external navigation requires permission.
        val targetHost = extractHost(targetUrl)
        val pageHost = extractHost(currentPageUrl)
        if (hasGesture && !sameSiteRegistrableDomain(targetHost, pageHost)) {
            return HiddenLinkEvaluation(
                intercept = true,
                hiddenUrl = targetUrl,
                mainUrl = null
            )
        }

        return HiddenLinkEvaluation(intercept = false, hiddenUrl = targetUrl)
    }

    fun formatDisplayHostAndPath(url: String, maxLength: Int = 96): String {
        val trimmed = url.trim()
        return if (trimmed.length <= maxLength) trimmed else trimmed.take(maxLength - 1) + "…"
    }
}
