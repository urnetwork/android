package com.bringyour.network.autofill

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.cert.Certificate
import javax.net.ssl.HttpsURLConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A native app's tie to a site (QD-1828): what a site's assetlinks.json must
 * say for the app to get its logins, and how the file is fetched, over a
 * fake https connection that records what the fetch set. Synthetic hosts,
 * packages and certificates only.
 */
class AutofillAppLinksTest {
    private val signer = "a1".repeat(32)
    private val second = "b2".repeat(32)
    private val app = AutofillRequester("org.example.shop", listOf(signer))
    private val settings = AutofillSettings.default()

    private fun fingerprint(hex: String) = hex.chunked(2).joinToString(":") { it.uppercase() }

    private fun statement(
        relation: String = "delegate_permission/common.get_login_creds",
        namespace: String = "android_app",
        packageName: String = "org.example.shop",
        vararg certs: String = arrayOf(signer),
    ) = """{"relation":["$relation"],"target":{"namespace":"$namespace","package_name":"$packageName",""" +
        """"sha256_cert_fingerprints":[${certs.joinToString(",") { "\"${fingerprint(it)}\"" }}]}}"""

    private fun links(vararg statements: String) = statements.joinToString(",", "[", "]")

    @Test
    fun aStatementDelegatingLoginsToThePackageAndItsSignerLinksIt() {
        val json = links(
            statement(relation = "delegate_permission/common.handle_all_urls"),
            """{"relation":["delegate_permission/common.get_login_creds"],"target":{"namespace":"web","site":"https://shop.example"}}""",
            statement(),
        )
        assertEquals(AutofillAppLink.LINKED, autofillAppLinkOf(json, app, settings))
        // fingerprints are compared as bytes, whatever their case
        assertEquals(AutofillAppLink.LINKED, autofillAppLinkOf(json.lowercase(), app, settings))
    }

    @Test
    fun anotherPackageAnotherSignerOrAnotherRelationDoesNot() {
        assertEquals(AutofillAppLink.NOT_LINKED, autofillAppLinkOf(links(statement(packageName = "org.example.other")), app, settings))
        assertEquals(AutofillAppLink.NOT_LINKED, autofillAppLinkOf(links(statement(certs = arrayOf(second))), app, settings))
        assertEquals(
            AutofillAppLink.NOT_LINKED,
            autofillAppLinkOf(links(statement(relation = "delegate_permission/common.handle_all_urls")), app, settings),
        )
        assertEquals(AutofillAppLink.NOT_LINKED, autofillAppLinkOf(links(statement(namespace = "web")), app, settings))
        assertEquals(AutofillAppLink.NOT_LINKED, autofillAppLinkOf("[]", app, settings))
        // a fingerprint that is not 32 bytes counts for nothing
        val short = """[{"relation":["delegate_permission/common.get_login_creds"],"target":{"namespace":"android_app",""" +
            """"package_name":"org.example.shop","sha256_cert_fingerprints":["A1:A1"]}}]"""
        assertEquals(AutofillAppLink.NOT_LINKED, autofillAppLinkOf(short, app, settings))
    }

    @Test
    fun everySignerTheAppHasNowMustBeListed() {
        val both = app.copy(signingCertSha256 = listOf(signer, second))
        assertEquals(AutofillAppLink.NOT_LINKED, autofillAppLinkOf(links(statement()), both, settings))
        assertEquals(AutofillAppLink.LINKED, autofillAppLinkOf(links(statement(certs = arrayOf(signer, second))), both, settings))
        // across the package's statements
        assertEquals(AutofillAppLink.LINKED, autofillAppLinkOf(links(statement(), statement(certs = arrayOf(second))), both, settings))
        // an app the platform gave no signer for is linked by nothing
        assertEquals(AutofillAppLink.NOT_LINKED, autofillAppLinkOf(links(statement()), app.copy(signingCertSha256 = emptyList()), settings))
    }

    @Test
    fun anIncludeIsNotFollowedAndAFileThatIsNotAListProvesNothing() {
        assertEquals(
            AutofillAppLink.NOT_LINKED,
            autofillAppLinkOf("""[{"include":"https://shop.example/more-links.json"}]""", app, settings),
        )
        assertEquals(AutofillAppLink.UNREADABLE, autofillAppLinkOf(statement(), app, settings))
        assertEquals(AutofillAppLink.UNREADABLE, autofillAppLinkOf("<html></html>", app, settings))
        assertEquals(AutofillAppLink.UNREADABLE, autofillAppLinkOf("", app, settings))
        val many = links(*Array(settings.appLinkMaxStatementCount) { statement(packageName = "org.example.other") }, statement())
        assertEquals(AutofillAppLink.UNREADABLE, autofillAppLinkOf(many, app, settings))
        assertEquals(
            AutofillAppLink.LINKED,
            autofillAppLinkOf(many, app, settings.copy(appLinkMaxStatementCount = settings.appLinkMaxStatementCount + 1)),
        )
    }

    @Test
    fun theFileIsTheSitesWellKnownAssetLinks() {
        assertEquals("https://shop.example/.well-known/assetlinks.json", autofillAssetLinksUrl("shop.example"))
        assertEquals("a1".repeat(32), autofillCertSha256Of(fingerprint("a1".repeat(32))))
        assertNull(autofillCertSha256Of("A1:A1"))
        assertNull(autofillCertSha256Of(fingerprint("a1".repeat(32)).replace(':', '-')))
        assertNull(autofillCertSha256Of(fingerprint("zz".repeat(32))))
    }

    private class Fetch(settings: AutofillSettings, private val make: (String) -> HttpURLConnection) {
        val opened = mutableListOf<HttpURLConnection>()
        val urls = mutableListOf<String>()
        var now = 0L

        // each reading of the clock moves it this far
        var step = 0L
        val fetcher = AutofillAppLinksFetcher(
            settings,
            runFetch = { it() },
            open = { url -> urls.add(url); make(url).also { opened.add(it) } },
            nanoTime = { now.also { now += step } },
        )

        fun check(host: String, requester: AutofillRequester): AutofillAppLink {
            var answer: AutofillAppLink? = null
            fetcher.check(host, requester) { answer = it }
            return answer!!
        }
    }

    @Test
    fun theFetchFollowsNoRedirectUsesNoCacheAndIsBoundedBeforeItIsChecked() {
        val fetch = Fetch(settings) { url -> FakeHttpsConnection(url, body = links(statement()).toByteArray()) }
        assertEquals(AutofillAppLink.LINKED, fetch.check("shop.example", app))
        assertEquals(listOf("https://shop.example/.well-known/assetlinks.json"), fetch.urls)
        val connection = fetch.opened.single() as FakeHttpsConnection
        assertFalse(connection.instanceFollowRedirects)
        assertFalse(connection.useCaches)
        assertEquals("GET", connection.requestMethod)
        assertEquals(settings.appLinkConnectMillis, connection.connectTimeout)
        assertEquals(settings.appLinkReadMillis, connection.readTimeout)
        assertEquals("application/json", connection.getRequestProperty("Accept"))
        assertTrue(connection.disconnected)
    }

    @Test
    fun anythingButABoundedTwoHundredOfJsonIsUnreadable() {
        val json = links(statement()).toByteArray()
        val cases = listOf<(String) -> FakeHttpsConnection>(
            // a redirect is not followed, even to the same site
            { FakeHttpsConnection(it, status = 301, headers = mapOf("location" to "https://www.shop.example/.well-known/assetlinks.json")) },
            { FakeHttpsConnection(it, status = 404) },
            { FakeHttpsConnection(it, headers = mapOf("content-type" to "text/html"), body = json) },
            { FakeHttpsConnection(it, headers = emptyMap(), body = json) },
            // declared too long, or longer than declared
            { FakeHttpsConnection(it, headers = mapOf("content-type" to "application/json", "content-length" to "${settings.appLinkMaxByteCount + 1}"), body = json) },
            { FakeHttpsConnection(it, body = json + ByteArray(settings.appLinkMaxByteCount) { ' '.code.toByte() }) },
            // not UTF-8
            { FakeHttpsConnection(it, body = byteArrayOf('['.code.toByte(), 0xff.toByte(), ']'.code.toByte())) },
            { FakeHttpsConnection(it, fail = IOException("no route")) },
        )
        for ((index, make) in cases.withIndex()) {
            val fetch = Fetch(settings, make)
            assertEquals("$index", AutofillAppLink.UNREADABLE, fetch.check("shop.example", app))
            val connection = fetch.opened.single() as FakeHttpsConnection
            assertTrue("$index", connection.disconnected)
            // a redirect's or an error's body is never read
            if (index < 2) {
                assertFalse("$index", connection.bodyRead)
            }
        }
        // a charset parameter is fine
        val charset = Fetch(settings) { FakeHttpsConnection(it, headers = mapOf("content-type" to "Application/JSON; charset=utf-8"), body = json) }
        assertEquals(AutofillAppLink.LINKED, charset.check("shop.example", app))
    }

    @Test
    fun aSlowFileAPlainHttpConnectionOrAnUnwrittenHostIsUnreadable() {
        val json = links(statement()).toByteArray()
        val slow = Fetch(settings) { FakeHttpsConnection(it, body = json) }
        slow.step = settings.appLinkFetchMillis * 1_000_000L
        assertEquals(AutofillAppLink.UNREADABLE, slow.check("shop.example", app))

        val plain = Fetch(settings) { url ->
            object : HttpURLConnection(URL(url)) {
                override fun disconnect() = Unit

                override fun usingProxy() = false

                override fun connect() = Unit
            }
        }
        assertEquals(AutofillAppLink.UNREADABLE, plain.check("shop.example", app))

        // only a host as autofillHostOf writes it is fetched
        val never = Fetch(settings) { error("nothing is opened") }
        for (host in listOf("Shop.Example", "shop.example/evil", "shop.example:8443", "user@shop.example", "10.0.0.1", "")) {
            assertEquals(host, AutofillAppLink.UNREADABLE, never.check(host, app))
        }
        assertTrue(never.urls.isEmpty())
    }
}

/** An https connection that answers as told and records what the fetch set. */
internal class FakeHttpsConnection(
    url: String,
    private val status: Int = 200,
    private val headers: Map<String, String> = mapOf("content-type" to "application/json"),
    private val body: ByteArray = ByteArray(0),
    private val fail: IOException? = null,
) : HttpsURLConnection(URL(url)) {
    var disconnected = false
    var bodyRead = false

    override fun getResponseCode(): Int {
        fail?.let { throw it }
        return status
    }

    override fun getHeaderField(name: String?): String? = headers[name?.lowercase()]

    override fun getInputStream(): InputStream {
        bodyRead = true
        return ByteArrayInputStream(body)
    }

    override fun connect() = Unit

    override fun disconnect() {
        disconnected = true
    }

    override fun usingProxy() = false

    override fun getCipherSuite(): String = ""

    override fun getLocalCertificates(): Array<Certificate>? = null

    override fun getServerCertificates(): Array<Certificate> = emptyArray()
}
