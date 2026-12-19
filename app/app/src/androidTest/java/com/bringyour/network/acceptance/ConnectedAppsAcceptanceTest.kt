package com.bringyour.network.acceptance

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.bringyour.network.R
import com.bringyour.network.ui.account.bridge.BridgeEndpoint
import com.bringyour.network.ui.account.bridge.BridgeSignInDialog
import com.bringyour.network.ui.account.bridge.BridgeSignInPage
import com.bringyour.network.ui.account.bridge.BridgeSignInRequest
import com.bringyour.network.ui.account.bridge.BridgeSignInResult
import com.bringyour.network.ui.account.bridge.BridgeSignInSource
import com.bringyour.network.ui.account.bridge.BridgeSignInState
import com.bringyour.network.ui.account.bridge.BridgeTarget
import com.bringyour.network.ui.account.connected.ConnectedAppConfirmation
import com.bringyour.network.ui.account.connected.ConnectedAppControls
import com.bringyour.network.ui.account.connected.ConnectedAppsChanges
import com.bringyour.network.ui.account.connected.ConnectedAppsState
import com.bringyour.network.ui.account.connected.decodeConnectedApps
import com.bringyour.network.ui.theme.URNetworkTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Device controls use local fixtures only. Never grant, revoke or publish a real site. */
class ConnectedAppsAcceptanceTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun tap(label: Int) {
        compose.onAllNodes(hasClickAction() and hasText(app.getString(label)))[0].performScrollTo().performClick()
    }

    @Test
    fun aReplacementOpeningNeedsAnotherConfirmationForTheSameGrant() {
        val origin = "https://reports.example:8443"
        val grant = "00000000-0000-4000-8000-000000000302"
        val member = "00000000-0000-4000-8000-000000000303"
        fun opening(scope: String) = decodeConnectedApps("""{
            "signed_in":true,"confirmation_scope":"$scope","sites":[{
                "origin":"$origin","host":"reports.example","port":8443,"last_sign_in_ms":1,"accept_charge":true,
                "charge":{"grant_id":"$grant","month_start":"2026-10-01","month_byte_count":1,
                "expire_ms":5000,"revoked":false}
            }]}""") as ConnectedAppsState.Loaded
        var read = opening("first")
        val calls = mutableListOf<List<String>>()
        val changes = ConnectedAppsChanges({ read }, { true }) { 1000 }
        compose.setContent {
            URNetworkTheme {
                if (changes.prompt == null) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        ConnectedAppControls(read.sites.single(), 1000, changes)
                    }
                }
                ConnectedAppConfirmation(changes) { shown ->
                    changes.submit(shown) { change ->
                        val confirmed = change.dispatch(
                            member,
                            revoke = { who, scope, id -> calls.add(listOf(who, scope, id)); """{"ok":true}""" },
                            forget = { _, _, _ -> error("Unexpected forget") },
                        )
                        changes.finish(change, confirmed)
                    }
                }
            }
        }
        tap(R.string.connected_apps_revoke)
        compose.onNodeWithText(origin).assertExists()
        compose.runOnIdle { read = opening("next") }
        tap(R.string.connected_apps_revoke)
        compose.runOnIdle { assertTrue(calls.isEmpty()) }
        tap(R.string.connected_apps_revoke)
        compose.onNodeWithText(origin).assertExists()
        tap(R.string.connected_apps_revoke)
        compose.runOnIdle { assertEquals(listOf(listOf(member, "next", grant)), calls) }
    }

    @Test
    fun aPublisherChangeBetweenReviewAndSaveCannotDisableSignIn() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val target = BridgeTarget("device", BridgeEndpoint(
            kind = "tls", port = 443, name = "inbox", address = "inbox.example:443", badge = "listed",
        ))
        var stillPublisher = true
        val writes = mutableListOf<BridgeSignInRequest>()
        val source = object : BridgeSignInSource {
            override fun current() = stillPublisher
            override fun verified() = stillPublisher
            override fun listenToNames(notify: () -> Unit): () -> Unit = {}
            override fun readName(target: BridgeTarget) = BridgeSignInState.read(target.entry, """{
                "may_edit_rules":true,"endpoints":[{
                    "name":"tls/443/inbox","port":443,"host":"inbox","published":true,"granted":true,
                    "agreed":true,"app_mode":"http","visitor_pays":"ask","audience":"members","open_routes":false,
                    "routes":[{"prefix":"/","mode":"required"}],"invites":[]
                }]}""")
            override fun saveName(request: BridgeSignInRequest): BridgeSignInResult {
                writes.add(request)
                return BridgeSignInResult.Saved
            }
        }
        val page = BridgeSignInPage(target, source, scope, Dispatchers.Unconfined)
        try {
            page.observe()
            compose.setContent { URNetworkTheme { BridgeSignInDialog(page, page::close) } }
            tap(R.string.bridge_visitor_sign_in)
            tap(R.string.bridge_visitor_link)
            tap(R.string.other_device_review)
            compose.onNodeWithText(app.getString(R.string.bridge_visitor_cutover)).assertExists()
            compose.runOnIdle { stillPublisher = false }
            tap(R.string.save)
            compose.onNodeWithText(app.getString(R.string.connected_apps_unconfirmed)).assertExists()
            compose.runOnIdle {
                assertEquals(BridgeSignInResult.Lost, page.result)
                assertTrue(writes.isEmpty())
            }
        } finally {
            compose.runOnIdle { page.close() }
            scope.cancel()
        }
    }
}
