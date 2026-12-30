package com.bringyour.network.ui.account.team

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Under an Owner's audit log, the signed changes that a shortened log decided, and nothing where there are none. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h2400dp")
class TeamAuditDecidedTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()

    private fun show(decided: List<TeamAuditDecided>) = compose.setContent {
        URNetworkTheme {
            TeamAuditFrame(
                TeamAuditUi(
                    read = PageRead(KitShown(KitBody.Content)), events = KitWindow(emptyList(), KitNewest.First), webhooksRead = null,
                    webhooks = emptyList(), webhooksReasonId = "", webhooksFull = false, change = null, decided = decided,
                ),
                SidecarHostState.Online, object : TeamAuditActions {}, onBack = {},
            )
        }
    }

    private fun has(text: String, count: Int = 1) = compose.onAllNodesWithText(text, substring = true).assertCountEquals(count)

    @Test
    fun aChangeSaysWhetherItTookEffectAndWhoSigned() {
        show(listOf(TeamAuditDecided("1", Sdk.SidecarTeamDecidedRemoveDevice, took = false, deviceName = "nas")))
        has(application.getString(R.string.team_audit_decided_title))
        has(application.getString(R.string.team_audit_decided_remove_device, "nas"))
        has(application.getString(R.string.team_audit_decided_not))
        has(application.getString(R.string.team_audit_decided_recovery))
    }

    @Test
    fun withNoneThereIsNoSection() {
        show(emptyList())
        has(application.getString(R.string.team_audit_decided_title), 0)
    }
}
