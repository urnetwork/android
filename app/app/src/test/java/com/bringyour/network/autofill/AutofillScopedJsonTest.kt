package com.bringyour.network.autofill

import com.bringyour.network.ui.burner.BurnerRead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillScopedJsonTest {
    private val site = AutofillSite("shop.example")
    private val target = AutofillSiteCheck.Verified(site)
    private val id = AutofillFixtures.shopOtter
    private val label = """{"entry_id":"$id","title":"shop","username":"name","urls":["https://shop.example"],"has_password":true,"has_totp":true}"""

    private fun ask(limit: Int = 2, withCode: Boolean = false, cursor: String = "") = AutofillAsk(target, limit, withCode, cursor = cursor)

    private fun labels(login: String = label, end: String = """"more":false""") =
        """{"ok":true,"accounts":{"logins":[$login],$end}}"""

    private fun answer(value: String) =
        """{"ok":true,"credential":{"entry_id":"$id","origin":"https://shop.example",$value}}"""

    @Test
    fun labelsMustBeCompleteDistinctAndScopedToTheVerifiedOrigin() {
        val accepted = AutofillJson.logins(labels(), ask()) as BurnerRead.Ok
        assertEquals(id, accepted.value.rows.single().entryId)
        assertEquals("", accepted.value.cursor)
        assertTrue(AutofillJson.logins(labels(), ask(limit = 0)) is BurnerRead.Failed)
        assertTrue(AutofillJson.logins(labels("$label,$label"), ask()) is BurnerRead.Failed)
        assertTrue(AutofillJson.logins(labels().replace("shop.example", "other.example"), ask()) is BurnerRead.Failed)
        assertTrue(AutofillJson.logins(labels().replace("has_password", "password"), ask()) is BurnerRead.Failed)
        assertTrue(AutofillJson.logins(labels().replace(""""has_totp":true""", """"has_totp":false"""), ask(withCode = true)) is BurnerRead.Failed)
        assertTrue(AutofillJson.logins("{", ask()) is BurnerRead.Failed)
    }

    @Test
    fun aLongerListComesWithACursorThatMovesOn() {
        val page = AutofillJson.logins(labels(end = """"more":true,"cursor":"b""""), ask(cursor = "a")) as BurnerRead.Ok
        assertEquals("b", page.value.cursor)
        // a page can hold no login and have more after it
        assertEquals(0, (AutofillJson.logins(labels("", """"more":true,"cursor":"b""""), ask()) as BurnerRead.Ok).value.rows.size)
        for (end in listOf(""""more":true""", """"more":true,"cursor":"""""", """"more":false,"cursor":"b"""", """"more":true,"cursor":"a"""")) {
            assertTrue(end, AutofillJson.logins(labels(end = end), ask(cursor = "a")) is BurnerRead.Failed)
        }
        assertEquals("""{"origin":"https://shop.example","max":2}""", AutofillJson.query(ask()))
        assertEquals(
            """{"app":true,"max":2,"with_code":true,"query":"corner shop","cursor":"a"}""",
            AutofillJson.query(AutofillAsk(AutofillSiteCheck.App(AutofillRequester("org.example", listOf("a1"))), 2, true, "corner shop", "a")),
        )
    }

    @Test
    fun aSecretBelongsToOneAccountOneOriginAndOneDisclosure() {
        val password = answer(""""username":"name","password":"synthetic"""")
        val code = answer(""""one_time_code":"023456","until_ms":123456""")
        val mixed = answer(""""one_time_code":"023456","until_ms":123456,"password":"synthetic"""")
        assertEquals("synthetic", (AutofillJson.secret(password, id, site) as BurnerRead.Ok).value.password)
        assertEquals("023456", (AutofillJson.code(code, id, site) as BurnerRead.Ok).value.single().code)
        assertTrue(AutofillJson.code(password, id, site) is BurnerRead.Failed)
        assertTrue(AutofillJson.secret(code, id, site) is BurnerRead.Failed)
        assertTrue(AutofillJson.secret(password, AutofillFixtures.shopHeron, site) is BurnerRead.Failed)
        assertTrue(AutofillJson.code(code, id, AutofillSite("other.example")) is BurnerRead.Failed)
        assertTrue(AutofillJson.secret(mixed, id, site) is BurnerRead.Failed)
        assertTrue(AutofillJson.code(mixed, id, site) is BurnerRead.Failed)
        assertTrue(AutofillJson.code(code.replace("023456", "not-a-code"), id, site) is BurnerRead.Failed)
    }
}
