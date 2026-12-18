package com.bringyour.network.credential

import com.bringyour.network.autofill.AutofillRole
import com.bringyour.network.autofill.AutofillSettings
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

        override fun categories(request: String): String = if (online) {
            """{"ok":true,"categories":{"ready":true,"addresses":["existing@net.example"],"more":false}}"""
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

        override fun fillLogins(request: String): String = error("unexpected login list")
        override fun answer(create: Boolean, request: String): String = error("unexpected authenticator request")
    }

    @Test
    fun aSignUpChoosesANewOrCurrentAddressAndSavesItsOwnLogin() {
        for (fresh in listOf(true, false)) {
            val book = FakeBook()
            val account = ProviderAccount("shop.example", null, settings, book)
            val choices = (account.choices() as ProviderChoices.ListOf).choices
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
    fun anOfflineReceiverAChangedAddressOrPendingApprovalNeverFills() {
        val book = FakeBook()
        val account = ProviderAccount("shop.example", null, settings, book)
        val choice = (account.choices() as ProviderChoices.ListOf).choices.first()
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
}
