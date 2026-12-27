package com.bringyour.network.ui.account.team

import android.app.Application
import android.content.ClipboardManager
import android.provider.Settings
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val MADE = 1_735_819_200_000L

/** The Team's sign-in key, on the provider's page and in the sheet that connects one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class TeamSignInKeysFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()

    private val used = TeamSignInKeyUi("k1", Sdk.SidecarTeamKeyUsed, MADE, 0, "PUBLIC-1")
    private val next = TeamSignInKeyUi("k2", Sdk.SidecarTeamKeyNext, MADE, 0, "PUBLIC-2", canUse = true)
    private val past = TeamSignInKeyUi("k0", Sdk.SidecarTeamKeyPast, MADE, MADE, "PUBLIC-0")
    private val address = "https://keys.example.test/k/1"
    private val whole = TeamSignInKeysUi(shown = true, url = address, keys = listOf(used, next, past))
    private var ui by mutableStateOf(page(whole))

    private val actions = object : TeamSignInActions {
        override fun makeKey() {
            asked += "make"
        }

        override fun openNewKey() {
            asked += "new"
        }

        override fun openUseKey(keyId: String) {
            asked += "use $keyId"
        }

        override fun confirmChange(id: Long) {
            asked += "confirm $id"
        }

        override fun closeChange(id: Long) {
            asked += "close $id"
        }
    }

    @Before
    fun still() {
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private fun page(keys: TeamSignInKeysUi, change: TeamSignInChangeUi? = null) = TeamSignInUi(
        PageRead(KitShown(KitBody.Content)), emptyList(), required = null, accessDays = null, late = TeamLate(emptyList(), more = false, reasonId = ""),
        syncOn = null, syncUrl = "", changeReasonId = "", form = null, sync = null, change = change, keys = keys,
    )

    private fun change(actId: String, stateId: String = Sdk.SidecarTeamStepConfirm, error: TeamRefusal? = null, keyFresh: Boolean = false) = TeamSignInChangeUi(
        7, actId, stateId, issuer = "", hasSecret = false, endsRequired = false, people = emptyList(), letInCount = 0, canSend = true, error = error,
        keyFresh = keyFresh,
    )

    private fun show(first: TeamSignInUi) {
        ui = first
        compose.setContent { URNetworkTheme { TeamSignInFrame(ui, SidecarHostState.Online, actions, onBack = {}) } }
    }

    private fun words(@StringRes id: Int, vararg values: Any) = application.getString(id, *values)
    // as the page writes a date (pageDate)
    private fun dateOf(millis: Long) =
        DateUtils.formatDateTime(application, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)

    private fun button(@StringRes id: Int) = compose.onNode(hasText(words(id)) and hasClickAction())
    private fun copied() = application.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()

    @Test
    fun aPageThatNeedsNoKeySaysNothingOfOne() {
        show(page(whole.copy(shown = false)))
        compose.onNodeWithText(words(R.string.team_key_title)).assertDoesNotExist()
        compose.onNodeWithText(address).assertDoesNotExist()
    }

    @Test
    fun theFirstKeyIsMadeWithoutAQuestion() {
        show(page(TeamSignInKeysUi(shown = true, canMake = true)))
        compose.onNodeWithText(words(R.string.team_key_none)).assertExists()
        button(R.string.team_key_make).performClick()
        compose.runOnIdle { assertEquals(listOf("make"), asked) }
        // on its way: no second press
        compose.runOnIdle { ui = page(TeamSignInKeysUi(shown = true, making = true), change(Sdk.SidecarTeamSignInMakeKey, Sdk.SidecarTeamStepSending)) }
        button(R.string.team_key_make).assertDoesNotExist()
        compose.runOnIdle {
            ui = page(
                TeamSignInKeysUi(shown = true, canMake = true),
                change(Sdk.SidecarTeamSignInMakeKey, Sdk.SidecarTeamStepFailed, TeamRefusal(Sdk.SidecarTeamErrorKeyWaits, "")),
            )
        }
        compose.onNodeWithText(words(R.string.team_key_error_waits)).assertExists()
        button(R.string.close).performClick()
        compose.runOnIdle { assertEquals(listOf("make", "close 7"), asked) }
    }

    @Test
    fun eachKeySaysWhatItIsAndGivesItsPublicHalf() {
        show(page(whole.copy(canNew = true)))
        compose.onNodeWithText(address).assertExists()
        compose.onNodeWithText(words(R.string.team_key_address_text)).assertExists()
        for (line in listOf(words(R.string.team_key_in_use), words(R.string.team_key_next), words(R.string.team_key_past, pageTime(MADE)))) {
            compose.onNodeWithText(line).assertExists()
        }
        compose.onAllNodes(hasText(words(R.string.team_key_made, dateOf(MADE)))).assertCountEquals(3)
        compose.onAllNodes(hasText(words(R.string.team_key_copy)) and hasClickAction())[1].performClick()
        compose.runOnIdle { assertEquals("PUBLIC-2", copied()) }
        button(R.string.team_key_use).performClick()
        button(R.string.team_key_new).performClick()
        compose.runOnIdle { assertEquals(listOf("use k2", "new"), asked) }
    }

    @Test
    fun whoMayNotChangeItCanCopyAndReadsWhy() {
        show(page(whole.copy(keys = listOf(used, next.copy(canUse = false)), reasonId = Sdk.SidecarTeamNotRole)))
        compose.onNodeWithText(words(R.string.team_reason_role)).assertExists()
        for (id in listOf(R.string.team_key_make, R.string.team_key_new, R.string.team_key_use)) button(id).assertDoesNotExist()
        compose.onAllNodes(hasText(words(R.string.team_key_copy)) and hasClickAction()).assertCountEquals(2)
    }

    @Test
    fun theNewKeyIsAskedForAndAFreshOneWarned() {
        var open by mutableStateOf(change(Sdk.SidecarTeamSignInUseKey))
        compose.setContent { URNetworkTheme { TeamSignInChangeStep(open, actions) } }
        compose.onNodeWithText(words(R.string.team_key_use_title)).assertExists()
        compose.onNodeWithText(words(R.string.team_key_use_fresh)).assertDoesNotExist()
        compose.runOnIdle { open = open.copy(keyFresh = true) }
        compose.onNodeWithText(words(R.string.team_key_use_fresh)).assertExists()
        button(R.string.team_key_use).performClick()
        compose.runOnIdle { open = open.copy(stateId = Sdk.SidecarTeamStepDone) }
        compose.onNodeWithText(words(R.string.team_key_use_done)).assertExists()
        compose.runOnIdle { open = change(Sdk.SidecarTeamSignInNewKey) }
        compose.onNodeWithText(words(R.string.team_key_new_text)).assertExists()
        compose.runOnIdle { open = change(Sdk.SidecarTeamSignInNewKey, Sdk.SidecarTeamStepFailed, TeamRefusal(Sdk.SidecarTeamErrorKeyGone, "")) }
        compose.onNodeWithText(words(R.string.team_key_error_gone)).assertExists()
        compose.runOnIdle { assertEquals(listOf("confirm 7"), asked) }
    }

    @Test
    fun theSheetThatConnectsAProviderHasTheKeyBeforeAnythingIsTyped() {
        val form = TeamProviderFormUi(
            3, Sdk.SidecarTeamStepEdit, issuer = "", clientId = "", authId = Sdk.SidecarTeamAuthPrivateKeyJwt, auths = listOf(Sdk.SidecarTeamAuthPrivateKeyJwt),
            needsSecret = false, needsKey = true, hasSecret = false, issuerErrorId = "", canSend = false, sendReasonId = "", error = null,
        )
        var shown by mutableStateOf(form)
        compose.setContent {
            URNetworkTheme { Column { TeamProviderFields(shown, enabled = true, actions, TeamSignInKeysUi(url = address, keys = listOf(used))) } }
        }
        compose.onNodeWithText(words(R.string.team_key_title)).assertExists()
        compose.onNodeWithText(address).assertExists()
        compose.runOnIdle { shown = form.copy(needsKey = false, needsSecret = true) }
        compose.onNodeWithText(address).assertDoesNotExist()
    }
}
