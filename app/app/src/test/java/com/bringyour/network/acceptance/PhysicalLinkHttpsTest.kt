package com.bringyour.network.acceptance

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The link precheck's HTTPS fetches, by step and family, without a network. */
class PhysicalLinkHttpsTest {
    private val ipv4 = InetAddress.getByAddress("api.synthetic.example", byteArrayOf(192.toByte(), 0, 2, 10))
    private val ipv6 = InetAddress.getByAddress("api.synthetic.example",
        byteArrayOf(0x20, 0x01, 0x0d, 0xb8.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1))

    /** A clock that each read advances by the step's own cost. */
    private class Clock {
        var nanos = 0L
        fun advance(millis: Long) { nanos += millis * 1_000_000 }
    }

    private class FakeConnection(
        private val clock: Clock,
        private val tlsMillis: Long,
        private val firstByteMillis: Long,
        private val response: String,
        private val tlsFailure: IOException? = null,
    ) : PhysicalLinkHttpsConnection {
        val written = ByteArrayOutputStream()
        var closed = false
        override fun startTls(host: String) {
            clock.advance(tlsMillis)
            tlsFailure?.let { throw it }
        }
        override fun hostnameVerified(host: String): Boolean = host == "api.synthetic.example"
        override val output: OutputStream get() = written
        override val input: InputStream = object : InputStream() {
            private val bytes = ByteArrayInputStream(response.toByteArray())
            private var first = true
            override fun read(): Int {
                if (first) {
                    first = false
                    clock.advance(firstByteMillis)
                }
                return bytes.read()
            }
        }
        override fun close() { closed = true }
    }

    @Test
    fun eachTargetIsFetchedOverBothFamiliesTimedByStep() {
        val clock = Clock()
        val connections = mutableListOf<FakeConnection>()
        val transport = object : PhysicalLinkHttpsTransport {
            override fun resolve(host: String): List<InetAddress> {
                clock.advance(30)
                if (host == "dns.google") throw UnknownHostException("synthetic")
                return listOf(ipv6, ipv4)
            }
            override fun connect(address: InetAddress, port: Int, timeoutMillis: Int): PhysicalLinkHttpsConnection {
                assertEquals(443, port)
                assertEquals(5_000, timeoutMillis)
                if (address == ipv6) {
                    clock.advance(5_000)
                    throw SocketTimeoutException("synthetic")
                }
                clock.advance(120)
                return FakeConnection(clock, 250, 1_800, "HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n").also { connections += it }
            }
        }
        val rows = physicalLinkHttpsProbe(
            listOf(PhysicalLinkHttpsTarget("platform-api", "api.synthetic.example", "/status"),
                PhysicalLinkHttpsTarget("doh", "dns.google", "/resolve?name=www.wikipedia.org&type=A")),
            transport, { clock.nanos },
        )
        assertEquals(4, rows.size)
        val api4 = rows[0]
        assertEquals(listOf("platform-api", "ipv4", "192.0.2.10"), listOf(api4["target"], api4["family"], api4["address"]))
        assertEquals(30.0, api4["resolveMs"])
        assertEquals(120.0, api4["connectMs"])
        assertEquals(250.0, api4["tlsMs"])
        assertEquals(1_800.0, api4["ttfbMs"])
        assertEquals(2_170.0, api4["totalMs"])
        assertEquals(200, api4["statusCode"])
        assertEquals(true, api4["hostnameVerified"])
        assertEquals(null, api4["failure"])
        assertEquals("GET /status HTTP/1.1\r\nHost: api.synthetic.example\r\nUser-Agent: urnetwork-link-check\r\nAccept: */*\r\n" +
            "Connection: close\r\n\r\n", connections.single().written.toString())
        assertTrue(connections.single().closed)
        val api6 = rows[1]
        assertEquals(listOf("ipv6", "2001:db8:0:0:0:0:0:1", "connect: SocketTimeoutException", -1.0, -1.0),
            listOf(api6["family"], api6["address"], api6["failure"], api6["tlsMs"], api6["ttfbMs"]))
        for (row in rows.drop(2)) {
            assertEquals("doh", row["target"])
            assertEquals("resolve: UnknownHostException", row["failure"])
            assertEquals(null, row["address"])
        }
    }

    @Test
    fun aFamilyWithoutAnAddressAndAFailedHandshakeAreRecorded() {
        val clock = Clock()
        var connection: FakeConnection? = null
        val transport = object : PhysicalLinkHttpsTransport {
            override fun resolve(host: String): List<InetAddress> = listOf(ipv4)
            override fun connect(address: InetAddress, port: Int, timeoutMillis: Int): PhysicalLinkHttpsConnection =
                FakeConnection(clock, 40, 0, "", SSLHandshakeException("synthetic")).also { connection = it }
        }
        val rows = physicalLinkHttpsProbe(listOf(PhysicalLinkHttpsTarget("platform-api", "api.synthetic.example", "/status")),
            transport, { clock.nanos })
        assertEquals("tls: SSLHandshakeException", rows[0]["failure"])
        assertEquals(0.0, rows[0]["connectMs"])
        assertEquals(-1.0, rows[0]["tlsMs"])
        assertTrue(checkNotNull(connection).closed)
        assertEquals("no-address", rows[1]["failure"])
        assertEquals("ipv6", rows[1]["family"])
    }

    @Test
    fun theTargetsAreTheAppsPlatformApiAndAPublicResolver() {
        assertEquals(listOf(PhysicalLinkHttpsTarget("platform-api", "api.bringyour.com", "/status"),
            PhysicalLinkHttpsTarget("doh", "dns.google", "/resolve?name=www.wikipedia.org&type=A")),
            physicalLinkHttpsTargets("https://api.bringyour.com/", "bringyour.com"))
        assertEquals("/v1/status", physicalLinkHttpsTargets("https://api.synthetic.example/v1", "bringyour.com")[0].path)
        for (url in listOf(null, "", "http://api.synthetic.example", "not a url")) {
            assertEquals(PhysicalLinkHttpsTarget("platform-api", "api.bringyour.com", "/status"),
                physicalLinkHttpsTargets(url, "bringyour.com")[0])
        }
    }

    @Test
    fun linkHttpsIsAStormCommandWithoutArguments() {
        requirePhysicalConnectStormCommand(true, PHYSICAL_LINK_HTTPS_VERB, "")
        assertThrows(IllegalArgumentException::class.java) { requirePhysicalConnectStormCommand(false, PHYSICAL_LINK_HTTPS_VERB, "") }
        assertThrows(IllegalArgumentException::class.java) { requirePhysicalConnectStormCommand(true, PHYSICAL_LINK_HTTPS_VERB, "ipv6") }
    }
}
