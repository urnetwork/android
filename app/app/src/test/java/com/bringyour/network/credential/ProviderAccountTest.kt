package com.bringyour.network.credential

import com.bringyour.network.autofill.AutofillRequester
import com.bringyour.network.autofill.AutofillRole
import com.bringyour.network.autofill.AutofillSettings
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sign-up against a synthetic live category list and a vault scoped to one site. */
class ProviderAccountTest {
    private val settings = AutofillSettings.default()

    private class FakeBook : ProviderBook {
        var online = true
        var pending = false
        var wrongSite = false
        var created = 0
        var saved = 0
        var selected = ""
        val password = "Aa0!".repeat(6)
        var addresses = listOf("existing@net.example")
        val asked = mutableListOf<Pair<String, String>>()

        // one page as the sdk answers it, its cursor the last row it holds
        private fun <T> page(request: String, rows: List<T>, name: (T) -> String): Pair<List<T>, String> {
            val ask = Json.parseToJsonElement(request).jsonObject
            val query = ask["query"]?.jsonPrimitive?.content.orEmpty()
            val cursor = ask["cursor"]?.jsonPrimitive?.content.orEmpty()
            asked.add(query to cursor)
            val max = ask.getValue("max").jsonPrimitive.content.toInt()
            val left = rows.filter { query in name(it) }.dropWhile { cursor.isNotEmpty() && name(it) != cursor }.drop(if (cursor.isEmpty()) 0 else 1)
            val shown = left.take(max)
            return shown to if (left.size > max) """"more":true,"cursor":"${name(shown.last())}"""" else """"more":false"""
        }

        override fun categories(request: String): String = if (online) {
            val (rows, end) = page(request, addresses) { it }
            """{"ok":true,"categories":{"ready":true,"addresses":[${rows.joinToString { "\"$it\"" }}],$end}}"""
        } else {
            """{"ok":true,"categories":{"ready":false,"receiver":"test-laptop","addresses":[],"more":false}}"""
        }

        override fun generatePassword(request: String): String {
            assertTrue("symbols" in request)
            return """{"password":"$password"}"""
        }

        override fun createCategory(request: String): String {
            created += 1
            assertEquals("https://shop.example", Json.parseToJsonElement(request).jsonObject.getValue("site").jsonPrimitive.content)
            if (pending) return """{"ok":true,"approval_id":"pending"}"""
            return """{"ok":true,"address":"fresh@net.example","entry_id":"new-id"}"""
        }

        override fun putEntry(request: String): String {
            saved += 1
            val value = Json.parseToJsonElement(request).jsonObject
            selected = value.getValue("username").jsonPrimitive.content
            assertEquals(JsonPrimitive(password), value["password"])
            assertEquals(value["username"], value["address"])
            assertEquals("""["https://shop.example"]""", value["urls"].toString())
            if (created == 0) assertFalse("entry_id" in value) else assertEquals(JsonPrimitive("new-id"), value["entry_id"])
            return """{"ok":true,"entry_id":"new-id"}"""
        }

        override fun fillCredential(request: String): String {
            val site = if (wrongSite) "other.example" else "shop.example"
            return """{"ok":true,"credential":{"entry_id":"new-id","origin":"https://$site","username":"$selected","password":"$password"}}"""
        }

        // each passkey's credential id
        var passkeys = emptyList<String>()

        override fun fillLogins(request: String): String {
            if ("rp_id" !in request) return """{"ok":true,"accounts":{"logins":[],"more":false}}"""
            val (rows, end) = page(request, passkeys) { it }
            val logins = rows.joinToString {
                """{"entry_id":"entry-$it","rp_id":"shop.example","credential_id":"$it","username":"name $it"}"""
            }
            return """{"ok":true,"accounts":{"logins":[$logins],$end}}"""
        }

        override fun answer(create: Boolean, request: String): String = error("unexpected authenticator request")
    }

    @Test
    fun aSignUpChoosesANewOrCurrentAddressAndSavesItsOwnLogin() = runBlocking {
        for (fresh in listOf(true, false)) {
            val book = FakeBook()
            val account = ProviderAccount("shop.example", null, settings, book)
            val choices = (account.choices() as ProviderChoices.ListOf).page.rows
            assertEquals(2, choices.size)
            assertEquals(0, book.saved)
            val fill = account.password(if (fresh) choices.first() else choices.last())
            assertEquals(if (fresh) 1 else 0, book.created)
            assertEquals(1, book.saved)
            assertEquals(if (fresh) "fresh@net.example" else "existing@net.example", fill.values[AutofillRole.USERNAME])
            assertEquals(book.password, fill.values[AutofillRole.PASSWORD])
            assertFalse(book.password in fill.toString())
        }
    }

    @Test
    fun anOfflineReceiverAChangedAddressOrPendingApprovalNeverFills() = runBlocking {
        val book = FakeBook()
        val account = ProviderAccount("shop.example", null, settings, book)
        val choice = (account.choices() as ProviderChoices.ListOf).page.rows.first()
        book.online = false
        assertEquals("test-laptop", (account.choices() as ProviderChoices.Elsewhere).receiver)
        assertTrue(runCatching { account.password(choice) }.isFailure)
        assertEquals(0, book.created)
        book.online = true
        assertTrue(runCatching { account.password(ProviderChoice("other", address = "stale@net.example")) }.isFailure)
        book.pending = true
        assertTrue(runCatching { account.password(choice) }.isFailure)
        assertEquals(0, book.saved)
        book.pending = false
        book.wrongSite = true
        assertTrue(runCatching { account.password(choice) }.isFailure)
        assertEquals(1, book.saved)
    }
    @Test
    fun aSignUpWithMoreAddressesThanAPageReachesTheLastAndSavesIt() = runBlocking {
        val book = FakeBook()
        book.addresses = (0 until 2 * settings.maxLoginCount + 1).map { "a%03d@net.example".format(it) }
        val account = ProviderAccount("shop.example", null, settings, book)
        val rows = mutableListOf<ProviderChoice>()
        var cursor = ""
        do {
            val page = (account.choices(cursor = cursor) as ProviderChoices.ListOf).page
            rows += page.rows
            cursor = page.cursor
        } while (cursor.isNotEmpty())
        // a new address once, then each of the person's
        assertEquals(listOf(null) + book.addresses, rows.map { it.address })
        val narrowed = (account.choices(query = "a100") as ProviderChoices.ListOf).page
        assertEquals(listOf(null, "a100@net.example"), narrowed.rows.map { it.address })
        // the address is checked again by itself, not by reading every page
        book.asked.clear()
        val fill = account.password(rows.last())
        assertEquals("a128@net.example", fill.values[AutofillRole.USERNAME])
        assertEquals(listOf("a128@net.example" to ""), book.asked)
    }

    private fun request(create: Boolean, listed: List<String>): PasskeyRequest {
        val ids = listed.joinToString { """{"type":"public-key","id":"$it"}""" }
        val json = if (create) CREATE.replace("EXCLUDED", ids) else GET.replace("ALLOWED", ids)
        return PasskeyRequest.parse(create, json, AutofillRequester("org.example.shop", listOf("a1".repeat(32))), null, null, settings)
    }

    @Test
    fun aPasskeyIsFoundOrRefusedOnWhicheverPageItIs() = runBlocking {
        val book = FakeBook()
        // ids as WebAuthn writes them: base64url
        book.passkeys = (0 until settings.maxLoginCount + 2).map { "cred%04d".format(it) }
        val last = book.passkeys.last()
        val signIn = ProviderAccount("shop.example", request(create = false, listOf(last)), settings, book)
        val found = (signIn.choices() as ProviderChoices.ListOf).page
        assertEquals(listOf(last), found.rows.map { it.credentialId })
        assertEquals("", found.cursor)
        // a registration that names it is refused though it is on the second page
        assertTrue(runCatching { ProviderAccount("shop.example", request(create = true, listOf(last)), settings, book).choices() }.isFailure)
        val fresh = ProviderAccount("shop.example", request(create = true, listOf("othercre")), settings, book).choices()
        assertEquals(listOf(null, "existing@net.example"), (fresh as ProviderChoices.ListOf).page.rows.map { it.address })
    }

    private companion object {
        const val CREATE = """
            {"rp":{"id":"shop.example"},"challenge":"Y2hhbGxlbmdl","user":{"id":"YWJj","name":"account"},
            "pubKeyCredParams":[{"type":"public-key","alg":-7}],"excludeCredentials":[EXCLUDED]}
        """
        const val GET = """{"rpId":"shop.example","challenge":"Y2hhbGxlbmdl","allowCredentials":[ALLOWED]}"""
    }
}
