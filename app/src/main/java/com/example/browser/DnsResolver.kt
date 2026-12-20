package com.example.browser

import com.example.data.prefs.DnsProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class DnsLookupResult(
    val host: String,
    val resolvedIps: List<String>,
    val latencyMs: Long,
    val blockedByDns: Boolean,
    val error: String? = null
)

object DnsResolver {
    suspend fun testLookup(
        provider: DnsProvider,
        customUrl: String,
        hostToQuery: String = "example.com"
    ): DnsLookupResult = withContext(Dispatchers.IO) {
        val base = when (provider) {
            DnsProvider.SYSTEM -> return@withContext DnsLookupResult(
                host = hostToQuery,
                resolvedIps = listOf("Using system / ISP DNS"),
                latencyMs = 0L,
                blockedByDns = false
            )
            DnsProvider.CUSTOM -> customUrl.trim()
            else -> provider.dohEndpoint
        }
        if (base.isBlank()) {
            return@withContext DnsLookupResult(
                host = hostToQuery,
                resolvedIps = emptyList(),
                latencyMs = 0L,
                blockedByDns = false,
                error = "Please enter a valid DoH endpoint URL"
            )
        }

        val start = System.currentTimeMillis()
        runCatching {
            val sep = if (base.contains("?")) "&" else "?"
            val queryUrl = "${base}${sep}name=${URLEncoder.encode(hostToQuery, "UTF-8")}&type=A"
            val conn = (URL(queryUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("Accept", "application/dns-json")
            }
            val code = conn.responseCode
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val latency = System.currentTimeMillis() - start
            if (code !in 200..299) {
                return@withContext DnsLookupResult(
                    host = hostToQuery,
                    resolvedIps = emptyList(),
                    latencyMs = latency,
                    blockedByDns = false,
                    error = "HTTP $code from DNS endpoint"
                )
            }
            val json = JSONObject(body)
            val answers = json.optJSONArray("Answer")
            val ips = mutableListOf<String>()
            if (answers != null) {
                for (i in 0 until answers.length()) {
                    val data = answers.getJSONObject(i).optString("data")
                    if (data.isNotBlank()) ips.add(data)
                }
            }
            val blocked = ips.any { it == "0.0.0.0" || it == "::" }
            DnsLookupResult(
                host = hostToQuery,
                resolvedIps = ips,
                latencyMs = latency,
                blockedByDns = blocked
            )
        }.getOrElse { err ->
            DnsLookupResult(
                host = hostToQuery,
                resolvedIps = emptyList(),
                latencyMs = System.currentTimeMillis() - start,
                blockedByDns = false,
                error = err.localizedMessage ?: "DNS query failed"
            )
        }
    }
}
