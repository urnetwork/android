package com.bringyour.network.ui.account.plans

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanPhoneSessionTest {
    private val scheme = "example.synthetic.plan"
    private val route = "$scheme:/cb/chatgpt"
    private val address = "https://provider.example/auth?state=synthetic&response_type=code" +
        "&code_challenge=example&code_challenge_method=S256&redirect_uri=$route"
    private val page = """{"id":"chatgpt","url":"$address","redirect_uri":"$route","expires_at_ms":1000}"""
    private val callback = "$route?state=synthetic&code=sample"
    private val grok = """{"id":"grok","url":"https://example.test/enter","expires_at_ms":1000,"user_code":"EX-AMPLE"}"""
    private val change = """{"id":"grok","url":"","standing":"Former","new":"Current","expires_at_ms":0}"""

    @Test
    fun oneExactStateAndPrivatePathOnly() {
        val shown = mutableListOf<PlanSignIn>()
        lateinit var phone: PlanPhoneSession
        phone = PlanPhoneSession(PlanProvider.CHATGPT, scheme, { true }, { 100L }, { shown.add(it) }) {
            assertEquals(address, it)
            for (bad in listOf(
                callback.replace(":/", ":///"),
                callback.replace(":/", "://another.example/"),
                callback.replace("/cb/", "/cb%2F"),
                callback.replace("chatgpt", "grok"),
                callback.replace("synthetic&", "another&"),
                "$callback#fragment",
                "$callback&state=synthetic",
                "$callback&code=other",
                "$callback&error=denied",
                "$route?code=sample",
            )) assertFalse(phone.receive(bad))
            assertTrue(phone.receive(callback))
            assertFalse(phone.receive(callback))
        }
        assertFalse(phone.receive(callback))
        assertEquals(callback, phone.open(page))
        assertEquals(listOf(PlanSignIn.Browser), shown)
        assertFalse(phone.receive(callback))
        assertTrue(runCatching { phone.open(page) }.isFailure)
    }

    @Test
    fun accountChangeNeedsASecondExplicitAnswerAndCannotRepeat() {
        var changeCount = 0
        val phone = PlanPhoneSession(PlanProvider.GROK, scheme, { true }, { 10L }, { step ->
            when (step) {
                is PlanSignIn.DeviceCode -> {
                    assertEquals("EX-AMPLE", step.code)
                    assertEquals("https://example.test/enter", step.address)
                }
                is PlanSignIn.ChangeAccount -> {
                    assertEquals("Former", step.standing)
                    assertEquals("Current", step.next)
                    changeCount++
                    step.approve()
                }
                else -> error("unexpected sign-in")
            }
        }, { error("no browser") })
        assertEquals("", phone.open(grok))
        assertEquals(0, changeCount)
        assertEquals("replace", phone.open(change))
        assertEquals(1, changeCount)
        assertTrue(runCatching { phone.open(change) }.isFailure)
        assertEquals(1, changeCount)
    }

    @Test
    fun rebindingWhileChoosingAnAccountCancelsItsAnswer() {
        lateinit var phone: PlanPhoneSession
        phone = PlanPhoneSession(PlanProvider.GROK, scheme, { true }, { 10L }, { step ->
            if (step is PlanSignIn.ChangeAccount) {
                phone.close()
                step.approve()
            }
        }, { error("no browser") })
        phone.open(grok)
        assertTrue(runCatching { phone.open(change) }.isFailure)
    }

    @Test
    fun aLateRedirectAndAnInvalidatedOwnerAreBothRefused() {
        for (expire in listOf(true, false)) {
            var valid = true
            var time = 100L
            lateinit var phone: PlanPhoneSession
            phone = PlanPhoneSession(PlanProvider.CHATGPT, scheme, { valid }, { time }, {}) {
                if (expire) time = 1000L else valid = false
                assertFalse(phone.receive(callback))
                phone.close()
            }
            assertTrue(runCatching { phone.open(page) }.isFailure)
        }
    }

    @Test
    fun unrelatedServiceAndMalformedRequestsNeverOpenOrEcho() {
        for (bad in listOf(
            grok, change, "sample", page.replace("https:", "http:"),
            page.replace("S256", "plain"), page.replace("provider.example", "user@provider.example"),
            page.replace("1000", "5"), page.replace(scheme, "example.other"),
        )) {
            var launched = false
            val phone = PlanPhoneSession(PlanProvider.CHATGPT, scheme, { true }, { 10L }, { launched = true }) {
                launched = true
            }
            val result = runCatching { phone.open(bad) }
            assertEquals("plan presentation refused", result.exceptionOrNull()?.message)
            assertFalse(launched)
        }
    }
}
