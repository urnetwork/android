package com.bringyour.network.ui.account.team

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The sheet that leaves a Team, in each of its states. What may stand in the way and that it is sent once is the controller's, and tested there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class TeamLeaveFixtureTest {
    @get:Rule val compose = createComposeRule()
    private var leave by mutableStateOf<TeamLeaveUi?>(null)
    private var needsBackup by mutableStateOf(false)
    private var read by mutableStateOf(true)
    private var sends = 0
    private var retries = 0
    private var closes = 0
    private var backups = 0

    private val confirm = TeamLeaveUi(
        id = 1, stateId = Sdk.SidecarTeamStepConfirm, networkId = "00000000-0000-4000-8000-000000000001", networkName = "North Fleet",
        signsForAdmins = false, waitingCount = 0, canConfirm = true, error = null,
    )

    @Before
    fun open() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        compose.setContent {
            URNetworkTheme {
                Column {
                    TeamLeaveContent(leave, needsBackup, onBackUp = { backups += 1 })
                    TeamLeaveFoot(leave, read, onConfirm = { sends += 1 }, onRetry = { retries += 1 }, onClose = { closes += 1 })
                }
            }
        }
    }

    private fun button(name: String) = compose.onNode(hasText(name) and hasClickAction())

    private fun show(state: TeamLeaveUi?) {
        compose.runOnIdle { leave = state }
        compose.waitForIdle()
    }

    @Test
    fun nothingIsAskedBeforeTheTeamWasRead() {
        button("Leave the Team").assertDoesNotExist()
        show(confirm.copy(stateId = Sdk.SidecarTeamStepChecking, canConfirm = false))
        button("Leave the Team").assertDoesNotExist()
    }

    @Test
    fun aMemberReadsWhatEndsAndWhatStays() {
        show(confirm)
        compose.onNodeWithText("Your access ends now, on all your devices. Your own account stays.").assertIsDisplayed()
        compose.onNodeWithText("The Team keeps its files, mail and agents, also those you made.").assertIsDisplayed()
        compose.onNodeWithText("Only an invite brings you back.").assertIsDisplayed()
        compose.onNodeWithText("You no longer sign changes for this Team.").assertDoesNotExist()
        compose.onNodeWithText("Back up first").assertDoesNotExist()
        button("Leave the Team").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, sends) }
    }

    @Test
    fun itWaitsUntilAllOfItWasRead() {
        read = false
        show(confirm)
        button("Leave the Team").assertIsNotEnabled()
        button("Cancel").assertIsEnabled()
    }

    @Test
    fun anAdminHearsWhatWaitsForThemAndIsOfferedToSaveTheKey() {
        needsBackup = true
        show(confirm.copy(signsForAdmins = true, waitingCount = 1))
        compose.onNodeWithText("You no longer sign changes for this Team.").assertIsDisplayed()
        compose.onNodeWithText("1 change waits for your signature. Another admin has to sign it.").assertIsDisplayed()
        button("Back up first").performClick()
        compose.runOnIdle {
            assertEquals(1, backups)
            assertEquals(0, sends)
        }
    }

    @Test
    fun theLastOwnerIsToldWhatToDoFirst() {
        show(confirm.copy(signsForAdmins = true, canConfirm = false, error = TeamRefusal(Sdk.SidecarTeamErrorLastOwner, "")))
        compose.onNodeWithText("You are the Team\u2019s last Owner. Make somebody else an Owner first, or delete the Team.").assertIsDisplayed()
        button("Leave the Team").assertIsNotEnabled()
        button("Cancel").assertIsEnabled()
    }

    @Test
    fun whileItIsSentNothingElseCanBeChosen() {
        needsBackup = true
        show(confirm.copy(stateId = Sdk.SidecarTeamStepSending, canConfirm = false))
        button("Cancel").assertIsNotEnabled()
        button("Back up first").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(0, sends) }
    }

    @Test
    fun aLostAnswerIsLookedUpAndNothingIsSentAgain() {
        show(confirm.copy(stateId = Sdk.SidecarTeamStepUnknown, canConfirm = false, error = TeamRefusal(Sdk.SidecarTeamErrorUnknown, "")))
        compose.onNodeWithText("The answer was lost. Check again to see whether you left.").assertIsDisplayed()
        button("Leave the Team").assertDoesNotExist()
        button("Check again").performClick()
        compose.runOnIdle {
            assertEquals(1, retries)
            assertEquals(0, sends)
        }
    }

    @Test
    fun aRefusalSaysThatThePersonIsStillInTheTeam() {
        show(confirm.copy(stateId = Sdk.SidecarTeamStepFailed, canConfirm = false, error = TeamRefusal("made_up", "server words")))
        compose.onNodeWithText("It did not work. You are still in the Team.").assertIsDisplayed()
        button("Try again").performClick()
        button("Close").performClick()
        compose.runOnIdle { assertEquals(listOf(1, 1, 0), listOf(retries, closes, sends)) }
    }

    @Test
    fun everyReasonHasItsOwnWords() {
        val words = mapOf(
            "last_owner" to R.string.team_leave_error_last_owner,
            "admins_unsigned" to R.string.team_leave_error_admins_unsigned,
            "too_few_admins" to R.string.team_leave_error_too_few_admins,
            "changed" to R.string.team_leave_error_changed,
            "offline" to R.string.team_leave_error_offline,
            "sign_in_again" to R.string.api_error_sign_in_again,
            "ambiguous" to R.string.team_leave_error_unknown,
        )
        for ((id, text) in words) assertEquals(id, text, teamLeaveError(TeamRefusal(id, "")))
        assertEquals(R.string.team_leave_error_failed, teamLeaveError(null))
    }
}
