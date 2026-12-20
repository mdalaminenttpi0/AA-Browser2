package com.example.browser

import android.webkit.CookieManager
import android.webkit.WebResourceResponse
import com.example.data.prefs.DnsProvider
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object DohHttpTransport {

    private const val CACHE_TTL_MS = 5 * 60 * 1000L

    private data class CachedDns(
        val addresses: List<InetAddress>,
        val expiresAtMs: Long
    )

    private val dnsCache = ConcurrentHashMap<String, CachedDns>()
    private val sessionFallbackHosts = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var activeProvider: DnsProvider = DnsProvider.CLOUDFLARE

    @Volatile
    private var activeCustomUrl: String = ""

    private val bootstrapClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(3500, TimeUnit.MILLISECONDS)
            .readTimeout(3500, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val customDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            return resolveWithDoh(hostname, activeProvider, activeCustomUrl)
        }
    }

    private val webClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(customDns)
            .connectTimeout(18, TimeUnit.SECONDS)
            .readTimeout(28, TimeUnit.SECONDS)
            .writeTimeout(18, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun updateActiveConfig(provider: DnsProvider, customUrl: String) {
        activeProvider = provider
        activeCustomUrl = customUrl
    }

    fun enableFallbackForHost(host: String?) {
        val clean = normalizeHost(host) ?: return
        sessionFallbackHosts.add(clean)
        dnsCache.remove(clean)
    }

    fun hasAnyFallbackHost(): Boolean = sessionFallbackHosts.isNotEmpty()

    fun isFallbackEnabledForHost(host: String?): Boolean {
        val clean = normalizeHost(host) ?: return false
        if (sessionFallbackHosts.contains(clean)) return true
        return sessionFallbackHosts.any { clean == it || clean.endsWith(".$it") }
    }

    fun clearHostCache(host: String? = null) {
        val clean = normalizeHost(host)
        if (clean == null) {
            dnsCache.clear()
        } else {
            dnsCache.remove(clean)
        }
    }

    fun resolveAddresses(
        hostname: String,
        provider: DnsProvider = activeProvider,
        customUrl: String = activeCustomUrl
    ): List<InetAddress> = resolveWithDoh(hostname, provider, customUrl)

    fun shouldInterceptWithDoh(
        dnsProvider: DnsProvider,
        host: String?,
        method: String?,
        requestHeaders: Map<String, String>?
    ): Boolean {
        val hasRange = requestHeaders?.keys?.any { it.equals("Range", ignoreCase = true) } == true
        return shouldUseDohForRequest(
            dnsProvider = dnsProvider,
            host = host,
            method = method,
            hasRangeHeader = hasRange,
            fallbackHosts = sessionFallbackHosts
        )
    }

    internal fun shouldUseDohForRequest(
        dnsProvider: DnsProvider,
        host: String?,
        method: String?,
        hasRangeHeader: Boolean,
        fallbackHosts: Set<String>
    ): Boolean {
        val cleanMethod = method?.trim()?.uppercase(Locale.ROOT) ?: return false
        if (cleanMethod != "GET" && cleanMethod != "HEAD") return false
        if (hasRangeHeader) return false
        val cleanHost = normalizeHost(host) ?: return false
        val isFallbackHost = fallbackHosts.any { cleanHost == it || cleanHost.endsWith(".$it") }
        if (isFallbackHost) return true
        if (dnsProvider == DnsProvider.SYSTEM) return false
        // Preserve Chromium native TLS fingerprint for Cloudflare Turnstile widget unless explicitly retried
        if (cleanHost == "challenges.cloudflare.com") return false
        return true
    }

    fun fetchForWebView(
        url: String,
        method: String,
        requestHeaders: Map<String, String>?,
        dnsProvider: DnsProvider,
        customDnsUrl: String
    ): WebResourceResponse? {
        activeProvider = if (dnsProvider == DnsProvider.SYSTEM) DnsProvider.CLOUDFLARE else dnsProvider
        activeCustomUrl = customDnsUrl

        return runCatching {
            val reqBuilder = Request.Builder().url(url)
            if (method.equals("HEAD", ignoreCase = true)) {
                reqBuilder.head()
            } else {
                reqBuilder.get()
            }

            var hasCookieHeader = false
            requestHeaders?.forEach { (key, value) ->
                val lower = key.lowercase(Locale.ROOT)
                if (lower != "accept-encoding" &&
                    lower != "host" &&
                    lower != "connection" &&
                    lower != "content-length"
                ) {
                    if (lower == "cookie") hasCookieHeader = true
                    reqBuilder.header(key, value)
                }
            }

            if (!hasCookieHeader) {
                val cmCookie = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
                if (!cmCookie.isNullOrBlank()) {
                    reqBuilder.header("Cookie", cmCookie)
                }
            }

            val response = webClient.newCall(reqBuilder.build()).execute()
            val finalUrl = response.request.url.toString()

            val setCookies = response.headers("Set-Cookie")
            if (setCookies.isNotEmpty()) {
                runCatching {
                    val cm = CookieManager.getInstance()
                    setCookies.forEach { cookie ->
                        cm.setCookie(finalUrl, cookie)
                    }
                }
            }

            val code = response.code
            if (code !in 100..599) {
                response.close()
                return null
            }

            val contentTypeHeader = response.header("Content-Type")
            val (mimeType, charset) = parseContentTypeAndCharset(contentTypeHeader)
            val reason = response.message.ifBlank { defaultReasonPhrase(code) }

            val cleanHeaders = linkedMapOf<String, String>()
            for (i in 0 until response.headers.size) {
                val name = response.headers.name(i)
                val lower = name.lowercase(Locale.ROOT)
                if (lower != "content-encoding" &&
                    lower != "content-length" &&
                    lower != "transfer-encoding" &&
                    lower != "set-cookie"
                ) {
                    cleanHeaders[name] = response.headers.value(i)
                }
            }

            val bodyStream = response.body?.byteStream() ?: ByteArrayInputStream(ByteArray(0))
            WebResourceResponse(
                mimeType,
                charset,
                code,
                reason,
                cleanHeaders,
                bodyStream
            )
        }.getOrNull()
    }

    private fun resolveWithDoh(
        hostname: String,
        provider: DnsProvider,
        customUrl: String
    ): List<InetAddress> {
        val cleanHost = hostname.trim().lowercase(Locale.ROOT)
        if (cleanHost.isEmpty()) return Dns.SYSTEM.lookup(hostname)

        // Direct IP literals do not need DoH lookup
        if (isIpLiteral(cleanHost)) {
            return listOf(InetAddress.getByName(cleanHost))
        }

        val now = System.currentTimeMillis()
        dnsCache[cleanHost]?.let { cached ->
            if (now < cached.expiresAtMs && cached.addresses.isNotEmpty()) {
                return cached.addresses
            }
        }

        val endpoints = buildDohEndpoints(provider, customUrl)
        for (endpoint in endpoints) {
            val resolvedIps = queryDohEndpoint(endpoint, cleanHost)
            if (resolvedIps.isNotEmpty()) {
                val inetList = resolvedIps.mapNotNull { ip ->
                    runCatching { InetAddress.getByName(ip) }.getOrNull()
                }
                if (inetList.isNotEmpty()) {
                    dnsCache[cleanHost] = CachedDns(inetList, now + CACHE_TTL_MS)
                    return inetList
                }
            }
        }

        val fallback = runCatching {
            Dns.SYSTEM.lookup(hostname).sortedByDescending { it is Inet4Address }
        }.getOrDefault(emptyList())
        if (fallback.isNotEmpty()) return fallback
        return Dns.SYSTEM.lookup(hostname)
    }

    private fun buildDohEndpoints(provider: DnsProvider, customUrl: String): List<String> {
        return buildList {
            when (provider) {
                DnsProvider.CLOUDFLARE -> {
                    add("https://1.1.1.1/dns-query")
                    add("https://1.0.0.1/dns-query")
                    add("https://8.8.8.8/resolve")
                }
                DnsProvider.GOOGLE -> {
                    add("https://8.8.8.8/resolve")
                    add("https://8.8.4.4/resolve")
                    add("https://1.1.1.1/dns-query")
                }
                DnsProvider.ADGUARD -> {
                    add(DnsProvider.ADGUARD.dohEndpoint)
                    add("https://1.1.1.1/dns-query")
                }
                DnsProvider.QUAD9 -> {
                    add(DnsProvider.QUAD9.dohEndpoint)
                    add("https://1.1.1.1/dns-query")
                }
                DnsProvider.CUSTOM -> {
                    val trimmed = customUrl.trim()
                    if (trimmed.startsWith("https://", ignoreCase = true)) {
                        add(trimmed)
                    }
                    add("https://1.1.1.1/dns-query")
                    add("https://8.8.8.8/resolve")
                }
                DnsProvider.SYSTEM -> {
                    add("https://1.1.1.1/dns-query")
                    add("https://8.8.8.8/resolve")
                }
            }
        }
    }

    private fun queryDohEndpoint(baseEndpoint: String, hostname: String): List<String> {
        return runCatching {
            val sep = if (baseEndpoint.contains("?")) "&" else "?"
            val encodedHost = URLEncoder.encode(hostname, "UTF-8")
            val queryUrl = "${baseEndpoint}${sep}name=$encodedHost&type=A"
            val req = Request.Builder()
                .url(queryUrl)
                .header("Accept", "application/dns-json")
                .build()
            bootstrapClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val body = resp.body?.string().orEmpty()
                parseDohJsonAddresses(body)
            }
        }.getOrDefault(emptyList())
    }

    internal fun parseDohJsonAddresses(jsonBody: String): List<String> {
        if (jsonBody.isBlank()) return emptyList()
        val answerKeyMatch = Regex(""""Answer"\s*:\s*\[""").find(jsonBody) ?: return emptyList()
        val startBracket = answerKeyMatch.range.last
        var depth = 0
        var inString = false
        var escaped = false
        var endBracket = -1
        for (i in startBracket until jsonBody.length) {
            val c = jsonBody[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (c == '\\' && inString) {
                escaped = true
                continue
            }
            if (c == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (c == '[') depth++
                else if (c == ']') {
                    depth--
                    if (depth == 0) {
                        endBracket = i
                        break
                    }
                }
            }
        }
        if (endBracket <= startBracket) return emptyList()
        val arrayContent = jsonBody.substring(startBracket + 1, endBracket)

        val ipv4 = mutableListOf<String>()
        val ipv6 = mutableListOf<String>()
        val objRegex = Regex("""\{[^{}]*\}""")
        val typeRegex = Regex(""""type"\s*:\s*(\d+)""")
        val dataRegex = Regex(""""data"\s*:\s*"([^"]+)"""")

        for (objMatch in objRegex.findAll(arrayContent)) {
            val objText = objMatch.value
            val type = typeRegex.find(objText)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: -1
            val data = dataRegex.find(objText)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (data.isBlank() || data == "0.0.0.0" || data == "::") continue
            when (type) {
                1 -> ipv4.add(data)
                28 -> ipv6.add(data)
            }
        }
        // Prefer IPv4 records to avoid broken carrier IPv6 routes causing ERR_TIMED_OUT
        return ipv4 + ipv6
    }

    internal fun parseContentTypeAndCharset(headerValue: String?): Pair<String, String> {
        if (headerValue.isNullOrBlank()) return "text/html" to "utf-8"
        val parts = headerValue.split(';').map { it.trim() }
        val mime = parts.firstOrNull()?.takeIf { it.contains('/') }?.lowercase(Locale.ROOT)
            ?: "application/octet-stream"
        val charset = parts.drop(1)
            .firstOrNull { it.lowercase(Locale.ROOT).startsWith("charset=") }
            ?.substringAfter('=')
            ?.trim()
            ?.trim('"', '\'')
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotBlank() }
            ?: "utf-8"
        return mime to charset
    }

    private fun normalizeHost(host: String?): String? =
        host?.trim()?.lowercase(Locale.ROOT)?.removePrefix("www.")?.takeIf { it.isNotBlank() }

    private fun isIpLiteral(host: String): Boolean {
        if (host.contains(':')) return true
        val parts = host.split('.')
        return parts.size == 4 && parts.all { part ->
            val num = part.toIntOrNull()
            num != null && num in 0..255
        }
    }

    private fun defaultReasonPhrase(code: Int): String = when (code) {
        200 -> "OK"
        204 -> "No Content"
        206 -> "Partial Content"
        301 -> "Moved Permanently"
        302 -> "Found"
        304 -> "Not Modified"
        400 -> "Bad Request"
        403 -> "Forbidden"
        404 -> "Not Found"
        500 -> "Internal Server Error"
        502 -> "Bad Gateway"
        503 -> "Service Unavailable"
        else -> "OK"
    }
}
