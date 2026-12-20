package com.example.browser

import android.annotation.SuppressLint
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.example.data.prefs.DnsProvider
import okhttp3.Dns
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local loopback HTTP/CONNECT tunnel proxy for Android WebView.
 *
 * By overriding WebView's proxy via [ProxyController] to `127.0.0.1:<port>`,
 * Chromium keeps its authentic BoringSSL TLS fingerprint, HTTP/2 stack, cookies,
 * POST bodies, Range streaming, WebSockets, and Cloudflare Turnstile widgets intact,
 * while TCP connections resolve hostnames via IPv4-first DNS-over-HTTPS (1.1.1.1 / 8.8.8.8)
 * so carrier DNS blackholing or broken ISP IPv6 routes cannot cause `net::ERR_TIMED_OUT`.
 */
object DohTunnelProxy {

    internal data class ConnectTarget(
        val host: String,
        val port: Int
    )

    internal data class RewrittenHttpRequest(
        val method: String,
        val host: String,
        val port: Int,
        val rewrittenRequestLine: String
    )

    private const val CONNECT_TIMEOUT_MS = 6500
    private const val MAX_HEADER_BYTES = 64 * 1024

    private val lock = Any()
    private val proxyApplied = AtomicBoolean(false)

    @Volatile
    private var currentProvider: DnsProvider = DnsProvider.CLOUDFLARE

    @Volatile
    private var currentCustomUrl: String = ""

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var listenPort: Int = -1

    @Volatile
    private var appliedPort: Int = -1

    private val directExecutor = Executor { runnable -> runnable.run() }

    private val workerPool: ExecutorService by lazy {
        Executors.newCachedThreadPool { r ->
            Thread(r, "AA-DohTunnelWorker").apply { isDaemon = true }
        }
    }

    fun isProxyOverrideActive(): Boolean = proxyApplied.get()

    @SuppressLint("RequiresFeature")
    fun syncWithWebView(provider: DnsProvider, customUrl: String) {
        currentProvider = provider
        currentCustomUrl = customUrl
        DohHttpTransport.updateActiveConfig(provider, customUrl)

        val needProxy = (provider != DnsProvider.SYSTEM) || DohHttpTransport.hasAnyFallbackHost()
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            proxyApplied.set(false)
            return
        }

        if (!needProxy) {
            if (proxyApplied.getAndSet(false)) {
                appliedPort = -1
                runCatching {
                    ProxyController.getInstance().clearProxyOverride(directExecutor) {}
                }
            }
            return
        }

        val port = ensureStarted()
        if (port <= 0) {
            proxyApplied.set(false)
            return
        }

        if (!proxyApplied.get() || appliedPort != port) {
            val config = ProxyConfig.Builder()
                .addProxyRule("127.0.0.1:$port")
                .addBypassRule("localhost")
                .addBypassRule("127.0.0.1")
                .addBypassRule("[::1]")
                .build()
            runCatching {
                ProxyController.getInstance().setProxyOverride(config, directExecutor) {}
                appliedPort = port
                proxyApplied.set(true)
            }.onFailure {
                proxyApplied.set(false)
            }
        }
    }

    private fun ensureStarted(): Int {
        synchronized(lock) {
            val existing = serverSocket
            if (existing != null && !existing.isClosed && listenPort > 0) {
                return listenPort
            }
            return runCatching {
                val ss = ServerSocket(0, 128, InetAddress.getByName("127.0.0.1"))
                serverSocket = ss
                listenPort = ss.localPort
                val acceptThread = Thread({
                    while (!ss.isClosed) {
                        val client = runCatching { ss.accept() }.getOrNull() ?: break
                        workerPool.execute { handleClient(client) }
                    }
                }, "AA-DohTunnelAccept").apply { isDaemon = true }
                acceptThread.start()
                listenPort
            }.getOrDefault(-1)
        }
    }

    private fun handleClient(client: Socket) {
        var upstream: Socket? = null
        try {
            client.soTimeout = 15_000
            client.tcpNoDelay = true

            val input = client.getInputStream()
            val output = client.getOutputStream()

            val headerBytes = readHttpHeaderBlock(input) ?: return
            val headerText = String(headerBytes, Charsets.ISO_8859_1)
            val lines = headerText.split("\r\n")
            val requestLine = lines.firstOrNull()?.trim().orEmpty()
            if (requestLine.isEmpty()) return

            if (requestLine.startsWith("CONNECT ", ignoreCase = true)) {
                val target = parseConnectTarget(requestLine) ?: run {
                    sendBadGateway(output, "400 Bad Request")
                    return
                }
                val addresses = resolveTargetAddresses(target.host)
                upstream = connectFirstReachable(addresses, target.port)
                if (upstream == null) {
                    sendBadGateway(output, "502 Bad Gateway")
                    return
                }
                upstream.tcpNoDelay = true
                output.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.US_ASCII))
                output.flush()

                client.soTimeout = 0
                upstream.soTimeout = 0
                relayBidirectional(client, upstream)
            } else {
                val hostHeader = lines.drop(1)
                    .firstOrNull { it.startsWith("Host:", ignoreCase = true) }
                    ?.substringAfter(':')
                    ?.trim()
                val parsed = rewriteAbsoluteHttpRequestLine(requestLine, hostHeader) ?: run {
                    sendBadGateway(output, "400 Bad Request")
                    return
                }
                val addresses = resolveTargetAddresses(parsed.host)
                upstream = connectFirstReachable(addresses, parsed.port)
                if (upstream == null) {
                    sendBadGateway(output, "502 Bad Gateway")
                    return
                }
                upstream.tcpNoDelay = true
                val rebuilt = buildString {
                    append(parsed.rewrittenRequestLine).append("\r\n")
                    for (i in 1 until lines.size) {
                        val line = lines[i]
                        if (line.isEmpty()) continue
                        if (line.startsWith("Proxy-Connection:", ignoreCase = true)) continue
                        append(line).append("\r\n")
                    }
                    append("\r\n")
                }
                val upstreamOut = upstream.getOutputStream()
                upstreamOut.write(rebuilt.toByteArray(Charsets.ISO_8859_1))
                upstreamOut.flush()

                client.soTimeout = 0
                upstream.soTimeout = 0
                relayBidirectional(client, upstream)
            }
        } catch (_: Exception) {
            // Connection closed / reset cleanly
        } finally {
            runCatching { upstream?.close() }
            runCatching { client.close() }
        }
    }

    private fun resolveTargetAddresses(host: String): List<InetAddress> {
        val provider = currentProvider
        if (provider == DnsProvider.SYSTEM && !DohHttpTransport.isFallbackEnabledForHost(host)) {
            val sys = runCatching {
                Dns.SYSTEM.lookup(host).sortedByDescending { it is Inet4Address }
            }.getOrDefault(emptyList())
            if (sys.isNotEmpty()) return sys
        }
        val effectiveProvider = if (provider == DnsProvider.SYSTEM) DnsProvider.CLOUDFLARE else provider
        return runCatching {
            DohHttpTransport.resolveAddresses(host, effectiveProvider, currentCustomUrl)
        }.getOrDefault(emptyList())
    }

    private fun connectFirstReachable(addresses: List<InetAddress>, port: Int): Socket? {
        if (addresses.isEmpty()) return null
        val ordered = (addresses.filterIsInstance<Inet4Address>() + addresses.filterNot { it is Inet4Address })
            .take(6)
        for (addr in ordered) {
            val sock = Socket()
            try {
                sock.connect(InetSocketAddress(addr, port), CONNECT_TIMEOUT_MS)
                return sock
            } catch (_: Exception) {
                runCatching { sock.close() }
            }
        }
        return null
    }

    private fun relayBidirectional(client: Socket, upstream: Socket) {
        val cIn = client.getInputStream()
        val cOut = client.getOutputStream()
        val uIn = upstream.getInputStream()
        val uOut = upstream.getOutputStream()

        val upstreamToClient = workerPool.submit {
            copyStreamQuietly(uIn, cOut)
            runCatching { client.shutdownOutput() }
        }
        try {
            copyStreamQuietly(cIn, uOut)
            runCatching { upstream.shutdownOutput() }
            runCatching { upstreamToClient.get() }
        } finally {
            upstreamToClient.cancel(true)
        }
    }

    private fun copyStreamQuietly(input: InputStream, output: OutputStream) {
        val buf = ByteArray(16 * 1024)
        try {
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                output.write(buf, 0, read)
                output.flush()
            }
        } catch (_: Exception) {
            // Stream ended or closed
        }
    }

    private fun readHttpHeaderBlock(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream(512)
        var state = 0
        while (out.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b < 0) return null
            out.write(b)
            state = when (state) {
                0 -> if (b == '\r'.code) 1 else 0
                1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                2 -> if (b == '\r'.code) 3 else 0
                3 -> if (b == '\n'.code) return out.toByteArray() else if (b == '\r'.code) 1 else 0
                else -> 0
            }
        }
        return null
    }

    private fun sendBadGateway(output: OutputStream, status: String) {
        runCatching {
            val msg = "HTTP/1.1 $status\r\nConnection: close\r\nContent-Length: 0\r\n\r\n"
            output.write(msg.toByteArray(Charsets.US_ASCII))
            output.flush()
        }
    }

    internal fun parseConnectTarget(requestLine: String): ConnectTarget? {
        val parts = requestLine.trim().split(Regex("""\s+"""))
        if (parts.size < 2 || !parts[0].equals("CONNECT", ignoreCase = true)) return null
        val authority = parts[1].trim()
        if (authority.isEmpty()) return null
        return if (authority.startsWith("[")) {
            val closeIdx = authority.indexOf(']')
            if (closeIdx <= 1) return null
            val host = authority.substring(1, closeIdx)
            val portPart = authority.substring(closeIdx + 1)
            val port = if (portPart.startsWith(":")) {
                portPart.substring(1).toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            } else 443
            ConnectTarget(host = host, port = port)
        } else {
            val colonIdx = authority.lastIndexOf(':')
            if (colonIdx > 0) {
                val host = authority.substring(0, colonIdx).trim()
                val port = authority.substring(colonIdx + 1).toIntOrNull()
                    ?.takeIf { it in 1..65535 } ?: return null
                if (host.isEmpty()) return null
                ConnectTarget(host = host, port = port)
            } else {
                ConnectTarget(host = authority, port = 443)
            }
        }
    }

    internal fun rewriteAbsoluteHttpRequestLine(
        requestLine: String,
        hostHeader: String? = null
    ): RewrittenHttpRequest? {
        val parts = requestLine.trim().split(Regex("""\s+"""))
        if (parts.size < 3) return null
        val method = parts[0].uppercase(Locale.ROOT)
        val target = parts[1]
        val version = parts[2]

        if (target.startsWith("http://", ignoreCase = true) ||
            target.startsWith("https://", ignoreCase = true)
        ) {
            val uri = runCatching { URI(target) }.getOrNull() ?: return null
            val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
            val defaultPort = if (uri.scheme.equals("https", ignoreCase = true)) 443 else 80
            val port = if (uri.port > 0) uri.port else defaultPort
            val rawPath = uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/"
            val rawQuery = uri.rawQuery?.let { "?$it" }.orEmpty()
            val originTarget = rawPath + rawQuery
            return RewrittenHttpRequest(
                method = method,
                host = host,
                port = port,
                rewrittenRequestLine = "$method $originTarget $version"
            )
        }

        val cleanHostHeader = hostHeader?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val hp = parseConnectTarget("CONNECT $cleanHostHeader $version")
        val resolvedHost = hp?.host ?: cleanHostHeader
        val resolvedPort = if (cleanHostHeader.contains(':')) (hp?.port ?: 80) else 80
        val relative = if (target.startsWith("/")) target else "/$target"
        return RewrittenHttpRequest(
            method = method,
            host = resolvedHost,
            port = resolvedPort,
            rewrittenRequestLine = "$method $relative $version"
        )
    }
}
