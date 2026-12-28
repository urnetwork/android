package com.bringyour.network.ui.account.team

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** An identity provider goes with the names of those whose access stays open in front of the person, and names them again after it (TM8). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w360dp-h1600dp")
class TeamProviderRemovalFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val sent = mutableListOf<Long>()

    private val effect = TeamProviderEffect(
        openCount = 3, open = listOf(TeamOpenPerson("m1", "sam@example.test", Sdk.SidecarTeamRoleMember)), hasMoreOpen = true,
        boundedCount = 2, overCount = 1, endsSync = true,
    )
    private var change by mutableStateOf(
        TeamSignInChangeUi(
            7, Sdk.SidecarTeamSignInRemove, Sdk.SidecarTeamStepChecking, issuer = "https://id.example.test", hasSecret = false, endsRequired = false,
            people = emptyList(), letInCount = 0, canSend = false, error = null,
        ),
    )

    private fun words(id: Int, vararg args: Any) = application.getString(id, *args)
    private fun text(id: Int, vararg args: Any) = compose.onNodeWithText(words(id, *args), substring = true)
    private fun remove() = compose.onNode(hasText(words(R.string.team_provider_remove)) and hasClickAction())

    private fun open() = compose.setContent {
        URNetworkTheme {
            TeamSignInChangeStep(change, object : TeamSignInChangeActions {
                override fun confirmChange(id: Long) { sent += id }
            })
        }
    }

    private fun assertEffect() {
        text(R.string.team_idp_open, "3").assertExists()
        compose.onNodeWithText("sam@example.test").assertExists()
        text(R.string.team_idp_open_more).assertExists()
        text(R.string.team_idp_bounded, "2").assertExists()
        text(R.string.team_idp_over, "1").assertExists()
        text(R.string.team_idp_sync_ends).assertExists()
    }

    @Test
    fun itIsAskedWithTheNamesAndSaysThemAgain() {
        open()
        // nothing to confirm before it is known whose access stays open
        text(R.string.team_idp_open, "3").assertDoesNotExist()
        compose.runOnIdle { change = change.copy(stateId = Sdk.SidecarTeamStepConfirm, canSend = true, effect = effect) }
        assertEffect()
        remove().performClick()
        compose.runOnIdle { assertEquals(listOf(7L), sent) }
        compose.runOnIdle { change = change.copy(stateId = Sdk.SidecarTeamStepDone, canSend = false) }
        text(R.string.team_provider_removed).assertExists()
        assertEffect()
    }

    @Test
    fun anUnreadEffectRemovesNothing() {
        change = change.copy(stateId = Sdk.SidecarTeamStepFailed, error = TeamRefusal(Sdk.SidecarTeamErrorFailed, ""))
        open()
        remove().assertIsNotEnabled()
        text(R.string.team_idp_sync_ends).assertDoesNotExist()
    }

    @Test
    fun aRemovalThatShutsNobodyOutSaysNoNumbers() {
        change = change.copy(stateId = Sdk.SidecarTeamStepConfirm, canSend = true, effect = TeamProviderEffect())
        open()
        remove().assertExists()
        for (id in listOf(R.string.team_idp_open, R.string.team_idp_bounded, R.string.team_idp_over)) text(id, "0").assertDoesNotExist()
        text(R.string.team_idp_sync_ends).assertDoesNotExist()
    }
}
