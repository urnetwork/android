package com.bringyour.network.ui.account.connected

import com.bringyour.network.sidecar.SidecarHostState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectedAppsChangesTest {
    private val grant = "00000000-0000-4000-8000-000000000302"
    private val member = "00000000-0000-4000-8000-000000000303"
    private val origin = "https://reports.example:8443"
    private var live = true
    private val source = ConnectedAppsScope { live }
    private val model = ConnectedAppsScreenModel(SidecarHostState.Online) { connectedAppsUnavailable }
    private val changes get() = model.changes

    private fun snapshot(scope: String = "opening", partial: Boolean = false) = """{
        "signed_in":true,"confirmation_scope":"$scope",
        "unavailable":${if (partial) """[{"part":"grants","code":"offline"}]""" else "[]"},
        "sites":[{"origin":"$origin","host":"reports.example","port":8443,"last_sign_in_ms":1,
            "accept_charge":true,"charge":{"grant_id":"$grant","month_start":"2026-10-01","month_byte_count":1,
            "expire_ms":9000000000000,"revoked":false}}]}"""

    private fun load(scope: String = "opening", partial: Boolean = false): ConnectedAppSite {
        val read = decodeConnectedApps(snapshot(scope, partial)) as ConnectedAppsState.Loaded
        assertTrue(model.publish(source, read))
        return (model.state as ConnectedAppsState.Loaded).sites.single()
    }

    private fun bind() {
        model.replace(source, ConnectedAppsState.Loading)
    }

    @Test
    fun unchangedRefreshPreservesConfirmationAndEachRequestUsesOnlyItsTargetOnce() {
        bind()
        val calls = mutableListOf<List<String>>()
        for (action in ConnectedAppAction.entries) {
            changes.open(load(), action)
            val shown = requireNotNull(changes.prompt)
            load()
            assertSame(shown, changes.prompt)
            changes.submit(shown) { change ->
                val ok = change.dispatch(
                    member,
                    revoke = { who, scope, id -> calls.add(listOf("revoke", who, scope, id)); """{"ok":true}""" },
                    forget = { who, scope, site -> calls.add(listOf("forget", who, scope, site)); """{"ok":true}""" },
                )
                assertTrue(ok)
                changes.submit(shown) { error("a second tap reached the transport") }
                changes.finish(change, ok)
            }
            changes.submit(shown) { error("a completed confirmation was reused") }
        }
        assertEquals(
            listOf(listOf("revoke", member, "opening", grant), listOf("forget", member, "opening", origin)),
            calls,
        )
    }

    @Test
    fun replacementIdenticalRowsAndPartialRepliesDoNotCarryAuthority() {
        bind()
        val site = load()
        changes.open(site, ConnectedAppAction.FORGET)
        val shown = requireNotNull(changes.prompt)
        load("new-login")
        assertNull(changes.prompt)
        changes.submit(shown) { error("new sign-in used an old confirmation") }
        changes.open(site, ConnectedAppAction.REVOKE)
        assertNull(changes.prompt)
        changes.open(load(partial = true), ConnectedAppAction.REVOKE)
        assertNull(changes.prompt)
        changes.open(load(), ConnectedAppAction.FORGET)
        val before = requireNotNull(changes.prompt)
        live = false
        changes.submit(before) { error("lost authority before dispatch") }
        assertNull(changes.prompt)
    }

    @Test
    fun refusalAndLateReceiptsNeverTriggerAnotherRequest() {
        bind()
        changes.open(load(), ConnectedAppAction.REVOKE)
        val shown = requireNotNull(changes.prompt)
        changes.submit(shown) { change ->
            val result = change.dispatch(
                member,
                revoke = { _, _, _ -> """{"ok":false,"code":"unknown_grant"}""" },
                forget = { _, _, _ -> error("refusal escalated to Forget") },
            )
            assertFalse(result)
            changes.finish(change, result)
        }
        assertTrue(changes.failed)
        changes.open(load(), ConnectedAppAction.FORGET)
        val old = requireNotNull(changes.prompt)
        changes.submit(old) {}
        model.replace(ConnectedAppsScope { true }, decodeConnectedApps(snapshot("other")))
        changes.finish(old, false)
        assertFalse(changes.failed)
        assertNull(changes.sending)
    }

    @Test
    fun expirationRevocationAndGrantOnlyRowsAreCheckedSeparately() {
        val site = (decodeConnectedApps(snapshot()) as ConnectedAppsState.Loaded).sites.single()
        val expiry = requireNotNull(site.charge).expiresAtMillis
        assertFalse(ConnectedAppAction.REVOKE.offered(site, expiry))
        assertTrue(ConnectedAppAction.FORGET.offered(site, expiry))
        assertFalse(ConnectedAppAction.REVOKE.offered(site.copy(chargeRefreshing = true), expiry - 1))
        val revoked = decodeConnectedApps(snapshot().replace("revoked\":false", "revoked\":true")) as ConnectedAppsState.Loaded
        assertFalse(ConnectedAppAction.REVOKE.offered(revoked.sites.single(), expiry - 1))
        val grantOnly = site.copy(lastSignInMillis = null)
        assertFalse(ConnectedAppAction.FORGET.offered(grantOnly, expiry - 1))
        assertTrue(ConnectedAppAction.REVOKE.offered(grantOnly, expiry - 1))
        assertEquals(connectedAppsUnavailable, decodeConnectedApps(
            """{"signed_in":false,"sites":[],"unavailable":[{"part":"sites","code":"wrong_member"}]}""",
        ))
    }
}
