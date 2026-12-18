package com.bringyour.network.ui.account.connected

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class ConnectedAppConfirmationFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val origin = "https://reports.example:8443"
    private val grant = "00000000-0000-4000-8000-000000000302"
    private val member = "00000000-0000-4000-8000-000000000303"
    private val calls = mutableListOf<List<String>>()
    private val read = decodeConnectedApps("""{"signed_in":true,"confirmation_scope":"opening","sites":[{
        "origin":"$origin","host":"reports.example","port":8443,"last_sign_in_ms":1,"accept_charge":true,
        "charge":{"grant_id":"$grant","month_start":"2026-10-01","month_byte_count":1,
        "expire_ms":5000,"revoked":false}}]}""") as ConnectedAppsState.Loaded
    private val changes = ConnectedAppsChanges({ read }, { true }) { 1000 }

    @Before
    fun page() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        compose.setContent {
            URNetworkTheme {
                if (changes.prompt == null) {
                    Column { ConnectedAppControls(read.sites.single(), 1000, changes) }
                }
                ConnectedAppConfirmation(changes) { shown ->
                    changes.submit(shown) { change ->
                        val ok = change.dispatch(
                            member,
                            revoke = { who, scope, id -> calls.add(listOf("revoke", who, scope, id)); """{"ok":true}""" },
                            forget = { who, scope, site -> calls.add(listOf("forget", who, scope, site)); """{"ok":true}""" },
                        )
                        changes.finish(change, ok)
                    }
                }
            }
        }
    }

    private fun tap(label: String) = compose.onNode(hasClickAction() and hasText(label)).performClick()

    @Test
    fun revokeNamesTheOriginAndTargetsOnlyTheReviewedGrant() {
        tap("Revoke data payment")
        compose.onNodeWithText(origin).assertExists()
        compose.runOnIdle { assertTrue(calls.isEmpty()) }
        tap("Revoke data payment")
        compose.runOnIdle { assertEquals(listOf(listOf("revoke", member, "opening", grant)), calls) }
    }

    @Test
    fun forgetRequiresItsOwnConfirmationAfterCancellation() {
        tap("Revoke data payment")
        tap("Cancel")
        tap("Forget site")
        compose.onNodeWithText(origin).assertExists()
        compose.runOnIdle { assertTrue(calls.isEmpty()) }
        tap("Forget site")
        compose.runOnIdle { assertEquals(listOf(listOf("forget", member, "opening", origin)), calls) }
    }
}
