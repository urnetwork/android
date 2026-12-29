package com.bringyour.network.ui.account.team

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The card over the rules that a device took after a long time offline, and the one press that puts it away. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h2400dp")
class TeamRulesTakenTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private var taken by mutableStateOf(TeamRulesTaken("7", compared = true))
    private val seen = mutableListOf<String>()

    private fun has(id: Int, count: Int = 1) = compose.onAllNodesWithText(application.getString(id), substring = true).assertCountEquals(count)

    private fun show() = compose.setContent {
        URNetworkTheme {
            TeamRulesFrame(
                TeamRulesUi(
                    read = PageRead(KitShown(KitBody.Content)), hasPolicy = true, ownSessions = "", ownSessionsReasonId = "", change = null,
                    check = TeamCheckUi(protocolId = Sdk.SidecarTeamAccessTcp), query = "", showSearch = false, of = null,
                    rules = KitWindow(emptyList(), KitNewest.First), waiting = emptyList(), neededCount = 1, adminCount = 2, taken = taken,
                ),
                "", SidecarHostState.Online,
                object : TeamRulesActions {
                    override fun seeTaken(key: String) { seen += key }
                },
                onBack = {},
            )
        }
    }

    @Test
    fun itSaysWhetherTheyAllowMoreOrThatItCannotTell() {
        show()
        has(R.string.team_rules_taken_same)
        has(R.string.team_rules_taken_body_unknown)
        compose.runOnIdle { taken = taken.copy(compared = false) }
        compose.waitForIdle()
        has(R.string.team_rules_taken_unknown)
        has(R.string.team_rules_taken_same, 0)
    }

    @Test
    fun thePressNamesWhatIsShownAndWaitsWhileItIsSaved() {
        show()
        val button = application.getString(R.string.team_rules_taken_seen)
        compose.onNodeWithText(button).performClick()
        assertEquals(listOf("7"), seen)
        compose.runOnIdle { taken = taken.copy(stepId = Sdk.SidecarTeamRulesTakenFailed) }
        compose.waitForIdle()
        has(R.string.team_rules_taken_failed)
        compose.runOnIdle { taken = taken.copy(stepId = Sdk.SidecarTeamRulesTakenWorking) }
        compose.waitForIdle()
        compose.onNodeWithText(button).assertIsNotEnabled()
    }
}
