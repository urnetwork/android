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

    private fun labels(login: String = label, more: Boolean = false) =
        """{"ok":true,"accounts":{"logins":[$login],"more":$more}}"""

    private fun answer(value: String) =
        """{"ok":true,"credential":{"entry_id":"$id","origin":"https://shop.example",$value}}"""

    @Test
    fun labelsMustBeCompleteDistinctAndScopedToTheVerifiedOrigin() {
        val accepted = AutofillJson.logins(labels(), target, 2) as BurnerRead.Ok
        assertEquals(id, accepted.value.single().entryId)
        assertTrue(AutofillJson.logins(labels(), target, 0) is BurnerRead.Failed)
        assertTrue(AutofillJson.logins(labels(more = true), target, 2) is BurnerRead.Failed)
        assertTrue(AutofillJson.logins(labels("$label,$label"), target, 2) is BurnerRead.Failed)
        assertTrue(AutofillJson.logins(labels().replace("shop.example", "other.example"), target, 2) is BurnerRead.Failed)
        assertTrue(AutofillJson.logins(labels().replace("has_password", "password"), target, 2) is BurnerRead.Failed)
        assertTrue(AutofillJson.logins("{", target, 2) is BurnerRead.Failed)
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
