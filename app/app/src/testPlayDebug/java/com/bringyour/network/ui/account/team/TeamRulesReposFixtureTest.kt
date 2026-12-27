package com.bringyour.network.ui.account.team

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.bringyour.network.ui.settings.devices.InboxKeysLoss
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What stands behind a yes to a change of the Team: whose devices read a repository afterwards, whom an SSH rule keeps out, and what may be lost for everyone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h2400dp")
class TeamRulesReposFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val review = TeamRulesChangeUi(id = 1, changeId = CHANGE_EDITS, stateId = Sdk.SidecarTeamRulesStepConfirm, canConfirm = true)
    private var change by mutableStateOf(review)
    private var waits by mutableStateOf(TeamWaitingChange("c1", Sdk.SidecarTeamChangeMemberRemove, neededCount = 2, endsMillis = 1_798_000_000_000))

    private fun words(id: Int, vararg values: Any) = application.getString(id, *values)

    private fun has(text: String, count: Int = 1) = compose.onAllNodesWithText(text, substring = true).assertCountEquals(count)

    @Test
    fun eachRepositorySaysOnlyWhatChangesForIt() {
        compose.setContent { URNetworkTheme { TeamRulesReviewFrame(change, object : TeamDraftActions {}) } }
        has(words(R.string.team_rules_repos_moved), 0)
        compose.runOnIdle { change = review.copy(repos = listOf(TeamRulesRepo("team/site", added = 3), TeamRulesRepo("team/keys", removed = 2, unseated = 4))) }
        compose.waitForIdle()
        for (line in listOf(
            words(R.string.team_rules_repos_moved), "team/site", "team/keys",
            words(R.string.team_rules_repo_gains, "3"), words(R.string.team_rules_repo_loses, "2"), words(R.string.team_rules_repo_unseated, "4"),
        )) has(line)
        has(words(R.string.team_rules_repo_gains, "0"), 0)
        has(words(R.string.team_rules_repo_loses, "0"), 0)
        has(words(R.string.team_rules_closed_enclaves), 0)
    }

    @Test
    fun anEnclaveThatNobodyGetsIntoIsNamedWithWhy() {
        change = review.copy(closedEnclaves = listOf(TeamRulePart(text = "tag:build", kindId = "", name = "tag:build")))
        compose.setContent { URNetworkTheme { TeamRulesReviewFrame(change, object : TeamDraftActions {}) } }
        for (line in listOf(words(R.string.team_rules_closed_enclaves), "tag:build", words(R.string.team_rules_closed_enclaves_why))) has(line)
        has(words(R.string.team_rules_repos_moved), 0)
    }

    /** Who proposed the removal saw it before their yes, and so does whoever signs after them. */
    @Test
    fun theSecondAdminSeesWhatMayBeLostForEveryone() {
        compose.setContent {
            URNetworkTheme {
                TeamWaitingChangeFrame(
                    TeamRulesUi(
                        read = PageRead(KitShown(KitBody.Content)), hasPolicy = true, ownSessions = "", ownSessionsReasonId = "", change = null,
                        check = TeamCheckUi(protocolId = Sdk.SidecarTeamAccessTcp), query = "", showSearch = false, of = null,
                        rules = KitWindow(emptyList(), KitNewest.First), waiting = listOf(waits),
                        sign = TeamSignUi(7, "c1", Sdk.SidecarTeamStepConfirm, completes = true), neededCount = 1, adminCount = 2,
                    ),
                    waits.key, SidecarHostState.Online, object : TeamRulesActions {}, onBack = {},
                )
            }
        }
        has(words(R.string.team_loses_title), 0)
        compose.runOnIdle { waits = waits.copy(losses = listOf(InboxKeysLoss("group", Sdk.SidecarInboxKeysNobody, "press@example.test"))) }
        compose.waitForIdle()
        for (line in listOf(words(R.string.team_loses_title), "press@example.test", words(R.string.inbox_keys_nobody))) has(line)
    }
}
