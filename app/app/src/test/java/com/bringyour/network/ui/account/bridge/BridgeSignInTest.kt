package com.bringyour.network.ui.account.bridge

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BridgeSignInTest {
    private val name = "tls/443/inbox"
    private val target = BridgeTarget("local", BridgeEndpoint(kind = "tls", port = 443, name = "inbox", badge = "listed"))
    private val endpoint = BridgeSignInEndpoint(
        name = name, host = "inbox", port = 443, published = true, granted = true, agreed = true,
        audience = "members-device", appMode = "http", openRoutes = false, pays = "ask",
        routes = listOf(BridgeSignInRoute("/", "required")), invites = emptyList(),
    )

    private class Source(var state: BridgeSignInState) : BridgeSignInSource {
        var live = true
        var changed: (() -> Unit)? = null
        val saved = mutableListOf<BridgeSignInRequest>()
        override fun current() = live
        override fun verified() = live
        override fun readName(target: BridgeTarget) = state
        override fun saveName(request: BridgeSignInRequest): BridgeSignInResult {
            saved.add(request)
            return BridgeSignInResult.Pending("approval")
        }
        override fun listenToNames(notify: () -> Unit): () -> Unit {
            changed = notify
            return { changed = null }
        }
    }

    @Test
    fun selectsTheExactPublishedRowAndRequiresTheRootByDefault() {
        val nameRow = """{"name":"$name","port":443,"host":"inbox","published":true,"granted":true,"agreed":true,
            "app_mode":"http","visitor_pays":"ask","audience":"members-device",
            "open_routes":false,"routes":[],"invites":[]}"""
        fun read(names: String) = BridgeSignInState.read(
            target.entry, """{"may_edit_rules":true,"endpoints":[$names]}""",
        )
        assertEquals(BridgeSignInState(endpoint, true), read(nameRow))
        assertNull(read(nameRow.replace("443", "444")))
        assertNull(read(nameRow.replace("inbox", "other")))
        assertNull(read("$nameRow,$nameRow"))
        assertNull(read(nameRow.replace("[]", """[{"prefix":"/","mode":"unknown"}]""").replaceAfter("\"invites\":", "[]}")))
    }

    @Test
    fun everyScopeAndRouteRequiresTheCorrectAuthorityAndOneReviewedTable() {
        val state = BridgeSignInState(endpoint, true)
        val member = state.copy(writer = false)
        val routes = endpoint.routes + BridgeSignInRoute("/help", "optional")
        assertTrue(BridgeSignInRequest.routes(state, routes).allowed(0))
        assertFalse(BridgeSignInRequest.routes(member, routes).allowed(0))
        assertFalse(BridgeSignInRequest.routes(state, routes.drop(1)).allowed(0))
        assertFalse(BridgeSignInRequest.routes(state, routes + routes.last()).allowed(0))
        assertFalse(BridgeSignInRequest.invites(member, emptyList()).allowed(0))
        for (audience in bridgeSignInAudiences) {
            for (pays in bridgeVisitPayments) assertTrue(BridgeSignInRequest.signIn(state, audience, pays).allowed(0))
        }
        assertFalse(BridgeSignInRequest.signIn(state, "", "off").allowed(0))
        for (audience in bridgeAnonymousAudiences) {
            assertFalse(BridgeSignInRequest.signIn(state, audience, "ask").allowed(0))
            assertTrue(BridgeSignInRequest.signIn(state, audience, "off").allowed(0))
        }
        for (stale in listOf(endpoint.copy(published = false), endpoint.copy(agreed = false), endpoint.copy(expires = 100))) {
            assertFalse(BridgeSignInRequest.signIn(BridgeSignInState(stale, true), "accounts", "off").allowed(101))
        }
        val calls = mutableListOf<List<String>>()
        fun save(change: BridgeSignInRequest) = change.send(
            signIn = { _, _, _ -> error("rule save tried to publish") },
            rules = { name, json -> calls.add(listOf(name, json)); """{"ok":true,"rules":"saved","grant_needed":true}""" },
            invite = { name, json -> calls.add(listOf(name, json)); """{"ok":true,"rules":"saved"}""" },
        )
        assertEquals(BridgeSignInResult.GrantNeeded, save(BridgeSignInRequest.routes(state, routes)))
        assertEquals(BridgeSignInResult.Saved, save(BridgeSignInRequest.invites(state, listOf("me@inbox.example"))))
        assertEquals(listOf(name, """[{"prefix":"/","mode":"required"},{"prefix":"/help","mode":"optional"}]"""), calls.first())
        assertEquals(listOf(name, """["me@inbox.example"]"""), calls.last())
    }

    @Test
    fun restoringOwnershipCannotReplayAnEarlierOpening() = runTest {
        val source = Source(BridgeSignInState(endpoint, true))
        val page = BridgeSignInPage(target, source, this, StandardTestDispatcher(testScheduler))
        page.observe()
        runCurrent()
        val old = BridgeSignInRequest.signIn(requireNotNull(page.shown), "accounts", "ask")
        page.preview(old)
        assertSame(old, page.review)
        source.state = source.state.copy(writer = false)
        source.changed?.invoke()
        runCurrent()
        page.confirm(old)
        assertNull(page.review)
        assertTrue(source.saved.isEmpty())
        val current = BridgeSignInRequest.signIn(requireNotNull(page.shown), "invited", "ask")
        page.preview(current)
        page.confirm(current)
        page.confirm(current)
        runCurrent()
        assertEquals(listOf(current), source.saved)
        assertTrue(page.result is BridgeSignInResult.Pending)
        val new = BridgeSignInRequest.signIn(requireNotNull(page.shown), "members", "off")
        page.preview(new)
        page.confirm(new)
        source.live = false
        runCurrent()
        assertEquals(listOf(current), source.saved)
        assertNull(page.shown)
        assertNull(source.changed)
        page.close()
    }

    @Test
    fun turningPaymentOffWaitsForActualCutover() {
        val change = BridgeSignInRequest.signIn(BridgeSignInState(endpoint, true), "accounts", "off")
        fun answer(reply: String) = change.send(
            { host, audience, pay ->
                assertEquals(listOf(name, "accounts", "off"), listOf(host, audience, pay))
                reply
            },
            { _, _ -> error("changed a route") }, { _, _ -> error("changed an invite") },
        )
        assertEquals(BridgeSignInResult.Lost, answer("""{"ok":false,"code":"wrong_network"}"""))
        assertEquals(BridgeSignInResult.NotPublisher, answer("""{"ok":false,"code":"not_publisher"}"""))
        assertEquals(BridgeSignInResult.NotWriter, answer("""{"ok":false,"code":"not_config_writer"}"""))
        assertEquals(BridgeSignInResult.ChargesPending, answer("""{"ok":false,"code":"charges_pending"}"""))
        assertEquals(BridgeSignInResult.ChargesPending, answer("""{"ok":true,"sign_in":"saved"}"""))
        assertTrue(answer("""{"ok":false,"code":"approval_pending","approval_id":"example"}""") is BridgeSignInResult.Pending)
        assertEquals(BridgeSignInResult.Saved, answer("""{"ok":true,"sign_in":"saved","charges_ended":true}"""))
        assertEquals("https://ur.io/docs/sign-in-with-urnetwork#visitor-tokens", VISITOR_CLAIMS)
    }
}
