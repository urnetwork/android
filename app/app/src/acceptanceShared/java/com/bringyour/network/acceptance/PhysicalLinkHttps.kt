package com.bringyour.network.acceptance

import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * The connect storm's link precheck from inside the app (runner link-https):
 * an HTTPS fetch over TCP and TLS to the platform API and to a DoH host, over
 * IPv4 and over IPv6, each timed by step: resolve, TCP connect, TLS handshake
 * and the first byte after the request. It runs before the storm's first
 * connect, so it leaves over the underlay itself. Evidence only: every
 * failure is recorded in its row and the command still completes.
 */
internal const val PHYSICAL_LINK_HTTPS_VERB = "link-https"

/** One fetch target: its name in the receipt, host and path. */
internal data class PhysicalLinkHttpsTarget(val name: String, val host: String, val path: String)

/**
 * The platform API's status from the app's own API URL, else the bundle's
 * API host; and dns.google's JSON resolver.
 */
internal fun physicalLinkHttpsTargets(apiUrl: String?, bundleHost: String): List<PhysicalLinkHttpsTarget> {
    val api = apiUrl?.takeIf { it.startsWith("https://") }?.let { runCatching { URI(it.trimEnd('/')) }.getOrNull() }
    val apiHost = api?.host?.takeIf { it.isNotEmpty() } ?: "api.$bundleHost"
    val apiPath = (api?.rawPath?.trimEnd('/').orEmpty()) + "/status"
    return listOf(
        PhysicalLinkHttpsTarget("platform-api", apiHost, apiPath),
        PhysicalLinkHttpsTarget("doh", "dns.google", "/resolve?name=www.wikipedia.org&type=A"),
    )
}

/** One connection, plain until its TLS handshake. */
internal interface PhysicalLinkHttpsConnection : Closeable {
    fun startTls(host: String)
    fun hostnameVerified(host: String): Boolean
    val input: InputStream
    val output: OutputStream
}

/** The resolver and connector a fetch uses; the session passes the platform's. */
internal interface PhysicalLinkHttpsTransport {
    fun resolve(host: String): List<InetAddress>
    fun connect(address: InetAddress, port: Int, timeoutMillis: Int): PhysicalLinkHttpsConnection
}

/** The platform's sockets: a TCP socket, then TLS over it with the host as SNI. */
internal object PhysicalLinkHttpsSockets : PhysicalLinkHttpsTransport {
    override fun resolve(host: String): List<InetAddress> = InetAddress.getAllByName(host).toList()

    override fun connect(address: InetAddress, port: Int, timeoutMillis: Int): PhysicalLinkHttpsConnection {
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(address, port), timeoutMillis)
            socket.soTimeout = timeoutMillis
        } catch (error: Exception) {
            socket.close()
            throw error
        }
        return object : PhysicalLinkHttpsConnection {
            private var tls: SSLSocket? = null
            override fun startTls(host: String) {
                val secure = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(socket, host, port, true) as SSLSocket
                tls = secure
                secure.soTimeout = timeoutMillis
                secure.startHandshake()
            }
            override fun hostnameVerified(host: String): Boolean =
                tls?.let { HttpsURLConnection.getDefaultHostnameVerifier().verify(host, it.session) } == true
            override val input: InputStream get() = checkNotNull(tls).inputStream
            override val output: OutputStream get() = checkNotNull(tls).outputStream
            override fun close() {
                tls?.close() ?: socket.close()
            }
        }
    }
}

/**
 * Each target over IPv4 and then IPv6: one row per target and family, in
 * that order. Times are milliseconds from a monotonic clock (-1 for a step
 * not reached): the resolve (once per target), the TCP connect, the TLS
 * handshake, and the first byte after the request was written. A family
 * without an address is "no-address"; any step that fails names itself and
 * its exception type, never a message.
 */
internal fun physicalLinkHttpsProbe(
    targets: List<PhysicalLinkHttpsTarget>,
    transport: PhysicalLinkHttpsTransport,
    nanoTime: () -> Long,
    timeoutMillis: Int = 5_000,
): List<Map<String, Any?>> {
    val rows = mutableListOf<Map<String, Any?>>()
    fun millis(from: Long, to: Long): Double = (to - from) / 1_000_000.0
    for (target in targets) {
        val resolveStarted = nanoTime()
        val resolved = try {
            Result.success(transport.resolve(target.host))
        } catch (error: Exception) {
            Result.failure(error)
        }
        val resolveMs = millis(resolveStarted, nanoTime())
        for (family in listOf("ipv4", "ipv6")) {
            val row = linkedMapOf<String, Any?>(
                "target" to target.name, "host" to target.host, "family" to family, "address" to null,
                "resolveMs" to resolveMs, "connectMs" to -1.0, "tlsMs" to -1.0, "ttfbMs" to -1.0, "totalMs" to -1.0,
                "statusCode" to 0, "hostnameVerified" to false, "failure" to null,
            )
            rows += row
            val failure = resolved.exceptionOrNull()
            if (failure != null) {
                row["failure"] = "resolve: ${failure.javaClass.simpleName}"
                continue
            }
            val address = resolved.getOrThrow().firstOrNull { if (family == "ipv4") it is Inet4Address else it is Inet6Address }
            if (address == null) {
                row["failure"] = "no-address"
                continue
            }
            row["address"] = address.hostAddress
            var step = "connect"
            var connection: PhysicalLinkHttpsConnection? = null
            val started = nanoTime()
            try {
                connection = transport.connect(address, 443, timeoutMillis)
                val connected = nanoTime()
                row["connectMs"] = millis(started, connected)
                step = "tls"
                connection.startTls(target.host)
                val secured = nanoTime()
                row["tlsMs"] = millis(connected, secured)
                row["hostnameVerified"] = connection.hostnameVerified(target.host)
                step = "request"
                connection.output.write(("GET ${target.path} HTTP/1.1\r\nHost: ${target.host}\r\n" +
                    "User-Agent: urnetwork-link-check\r\nAccept: */*\r\nConnection: close\r\n\r\n").toByteArray(Charsets.US_ASCII))
                connection.output.flush()
                val requested = nanoTime()
                step = "first-byte"
                val first = connection.input.read()
                check(first >= 0) { "connection closed before a response" }
                val firstByte = nanoTime()
                row["ttfbMs"] = millis(requested, firstByte)
                row["totalMs"] = millis(started, firstByte)
                step = "status-line"
                val line = StringBuilder().append(first.toChar())
                while (line.length < 64) {
                    val next = connection.input.read()
                    if (next < 0 || next == '\r'.code || next == '\n'.code) break
                    line.append(next.toChar())
                }
                row["statusCode"] = Regex("^HTTP/[0-9.]+ ([0-9]{3})").find(line)?.groupValues?.get(1)?.toInt() ?: 0
            } catch (error: InterruptedException) {
                throw error
            } catch (error: Exception) {
                row["failure"] = "$step: ${error.javaClass.simpleName}"
            } finally {
                runCatching { connection?.close() }
            }
        }
    }
    return rows
}
