package com.bringyour.network.credential

import com.bringyour.network.autofill.AutofillRequester
import com.bringyour.network.autofill.AutofillSettings
import com.bringyour.network.autofill.AutofillTrustedBrowser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic WebAuthn requests and an authenticator that has no key material. */
class PasskeyRequestTest {
    private val caller = AutofillRequester("test.browser", listOf("ba".repeat(32)))
    private val settings = AutofillSettings.default().copy(
        trustedBrowsers = listOf(AutofillTrustedBrowser(caller.packageName, caller.signingCertSha256.toSet())),
    )
    private val creation = """
        {"rp":{"id":"shop.example"},"challenge":"Y2hhbGxlbmdl","user":{"id":"YWJj","name":"account"},
        "pubKeyCredParams":[{"type":"public-key","alg":-7}],"excludeCredentials":[{"type":"public-key","id":"b2xk"}]}
    """.trimIndent()
    private val assertion = """
        {"rpId":"shop.example","challenge":"Y2hhbGxlbmdl","allowCredentials":[{"type":"public-key","id":"YWJj"}]}
    """.trimIndent()

    private class FakeAuthenticator : PasskeyAuthenticator {
        var calls = 0
        var id = "YWJj"

        override fun answer(create: Boolean, request: String): String {
            calls += 1
            val parsed = Json.parseToJsonElement(request).jsonObject
            assertEquals(JsonPrimitive("shop.example"), parsed["rp_id"])
            assertEquals(JsonPrimitive("entry"), parsed["entry_id"])
            assertEquals(JsonPrimitive(true), parsed["user_verified"])
            assertFalse("replace" in parsed)
            assertTrue(("client_data_hash" in parsed) xor ("challenge" in parsed))
            val key = if (create) "registration" else "assertion"
            val response = if (create) {
                assertEquals(JsonPrimitive("YWJj"), parsed["user_handle"])
                assertEquals(JsonPrimitive("account"), parsed["user_name"])
                """"attestationObject":"YWJj","publicKey":"YWJj","publicKeyAlgorithm":-7"""
            } else {
                assertEquals("""["YWJj"]""", parsed["allow_credentials"].toString())
                """"signature":"YWJj","userHandle":"YWJj""""
            }
            return """{"ok":true,"$key":{"type":"public-key","id":"$id","rawId":"$id","response":{"authenticatorData":"YWJj","clientDataJSON":"YWJj",$response}}}"""
        }
    }

    private fun read(
        create: Boolean = false,
        request: String = if (create) creation else assertion,
        requester: AutofillRequester = caller,
        origin: String? = "https://account.shop.example",
        hash: ByteArray? = null,
    ): PasskeyRequest = PasskeyRequest.parse(create, request, requester, origin, hash, settings)

    @Test
    fun aBrowserNeedsAllReleaseSignersAndItsOwnSite() {
        for (origin in listOf("https://othershop.example", "https://shop.example:444", "https://shop.example/path", "http://shop.example")) {
            assertTrue(runCatching { read(origin = origin) }.isFailure)
        }
        val second = caller.copy(signingCertSha256 = caller.signingCertSha256 + "bc".repeat(32))
        assertTrue(runCatching { read(requester = second) }.isFailure)
        assertTrue(runCatching { read(hash = ByteArray(31)) }.isFailure)
        assertTrue(runCatching { read(request = assertion.replace("YWJj", "YWJj=")) }.isFailure)
        assertTrue(runCatching { read(create = true, request = creation.replace("-7", "-257")) }.isFailure)
        assertTrue(runCatching { read(request = "{}") }.isFailure)
    }

    @Test
    fun theSiteIsReadBeforeBurnerIsOfferedAndAnUnreadableRequestNamesNone() {
        assertEquals("shop.example", PasskeyRequest.siteOf(true, creation, settings))
        assertEquals("shop.example", PasskeyRequest.siteOf(false, assertion, settings))
        for (json in listOf("", "{}", "[]", "{", """{"rpId":""}""", """{"rpId":7}""", """{"rp":"ur.io"}""")) {
            assertNull(PasskeyRequest.siteOf(true, json, settings))
            assertNull(PasskeyRequest.siteOf(false, json, settings))
        }
        assertNull(PasskeyRequest.siteOf(false, assertion, settings.copy(maxPasskeyRequestChars = 10)))
    }

    @Test
    fun creationAndAssertionRequireTheSelectedEntryAndVerifiedPerson() {
        val auth = FakeAuthenticator()
        val create = read(create = true, hash = ByteArray(32))
        assertFalse(create.permits("b2xk"))
        assertTrue(runCatching { create.answer(auth, "entry", null, false, false) }.isFailure)
        assertTrue(runCatching { create.answer(auth, "entry", "b2xk", true, false) }.isFailure)
        assertEquals(0, auth.calls)
        val registration = create.answer(auth, "entry", null, true, false)
        assertTrue("attestationObject" in registration)
        val get = read()
        assertTrue(runCatching { get.answer(auth, "entry", "b2xk", true, false) }.isFailure)
        assertEquals(1, auth.calls)
        assertTrue("signature" in get.answer(auth, "entry", "YWJj", true, false))
        auth.id = "b2xk"
        assertTrue(runCatching { get.answer(auth, "entry", "YWJj", true, false) }.isFailure)
    }

    @Test
    fun aNativeCallerNeedsDelegationAndCannotSupplyAHash() {
        assertTrue(runCatching { read(origin = null, hash = ByteArray(32)) }.isFailure)
        val auth = FakeAuthenticator()
        val get = read(origin = null)
        assertTrue(get.origin.startsWith("android:apk-key-hash:"))
        assertTrue(runCatching { get.answer(auth, "entry", "YWJj", true, false) }.isFailure)
        assertEquals(0, auth.calls)
        assertTrue("signature" in get.answer(auth, "entry", "YWJj", true, true))
    }
}
