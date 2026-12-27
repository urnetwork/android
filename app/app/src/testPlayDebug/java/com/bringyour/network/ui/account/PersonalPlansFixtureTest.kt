package com.bringyour.network.ui.account

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.account.plans.PersonalPlanUi
import com.bringyour.network.ui.account.plans.PersonalPlansActions
import com.bringyour.network.ui.account.plans.PersonalPlansUi
import com.bringyour.network.ui.account.plans.PlanStepUi
import com.bringyour.network.ui.account.plans.PlansFrame
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The person's own plans (DESIGN-UI A6): each button is one that the row allows, and each act the controller's own. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h891dp")
class PersonalPlansFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()
    private var ui by mutableStateOf(PersonalPlansUi())

    private val actions = object : PersonalPlansActions {
        override fun clearError() {
            asked += "clear"
        }

        override fun connect(plan: String) {
            asked += "connect $plan"
        }

        override fun connectAnother(plan: String) {
            asked += "another $plan"
        }

        override fun disconnect(plan: String) {
            asked += "disconnect $plan"
        }

        override fun tryAgain(plan: String) {
            asked += "again $plan"
        }

        override fun setLimitWait(plan: String, wait: Boolean) {
            asked += "wait $plan $wait"
        }

        override fun setBackground(plan: String, on: Boolean) {
            asked += "background $plan $on"
        }

        override fun proceed(revision: String) {
            asked += "proceed $revision"
        }

        override fun cancel() {
            asked += "cancel"
        }
    }

    private val links = object : UriHandler {
        override fun openUri(uri: String) {
            asked += "open $uri"
        }
    }

    private fun words(@StringRes id: Int, vararg values: Any) = application.getString(id, *values)

    private val plan = PersonalPlanUi("grok", "Grok", "xAI", Sdk.SidecarPersonalPlanNotConnected)

    private fun page(plan: PersonalPlanUi, step: PlanStepUi? = null, errorId: String = "") =
        PersonalPlansUi(PageRead(kitShown("content", "", false)), listOf(plan), step, errorPlan = plan.key, errorId = errorId)

    private fun show(first: PersonalPlansUi) {
        ui = first
        compose.setContent {
            URNetworkTheme {
                CompositionLocalProvider(LocalUriHandler provides links) { PlansFrame(ui, actions, onBack = {}) }
            }
        }
        compose.waitForIdle()
    }

    private fun reach(text: String) = compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))

    private fun tap(@StringRes id: Int, vararg values: Any) {
        val text = words(id, *values)
        reach(text)
        compose.onNodeWithText(text).performClick()
        compose.waitForIdle()
    }

    private fun has(text: String) {
        reach(text)
        compose.onNodeWithText(text, substring = true).assertExists()
    }

    private fun hasNot(@StringRes id: Int, vararg values: Any) = compose.onNodeWithText(words(id, *values)).assertDoesNotExist()

    @Test
    fun aPlanOffersWhatItsRowAllowsAndNothingElse() {
        show(page(plan))
        for (id in listOf(R.string.plans_connect, R.string.plans_sign_in_again, R.string.plans_use_another, R.string.plans_disconnect, R.string.plans_try_again)) hasNot(id)

        ui = page(plan.copy(canConnect = true))
        compose.waitForIdle()
        tap(R.string.plans_connect)
        ui = page(plan.copy(canConnect = true, canUseAnother = true, knownAccount = "dana@example.com"))
        compose.waitForIdle()
        tap(R.string.plans_continue_as, "dana@example.com")
        tap(R.string.plans_use_another)
        assertEquals(listOf("connect grok", "connect grok", "another grok"), asked)
    }

    @Test
    fun aLimitLeadsToTheCompanysPageAndIsAskedAgain() {
        show(page(plan.copy(state = Sdk.SidecarPersonalPlanLimited, usageUrl = "https://grok.example.com/usage", canTryAgain = true, canSetLimitWait = true)))
        compose.onNodeWithText(words(R.string.plans_limit_unknown, "xAI")).assertExists()
        tap(R.string.plans_manage_usage)
        tap(R.string.plans_try_again)
        tap(R.string.plans_wait_limit)
        assertEquals(listOf("open https://grok.example.com/usage", "again grok", "wait grok true"), asked)
    }

    @Test
    fun theBackgroundIsAskedAboutAndOnlyItsButtonAnswers() {
        show(page(plan.copy(state = Sdk.SidecarPersonalPlanActive, canSetBackground = true, canDisconnect = true)))
        tap(R.string.plans_background)
        ui = page(ui.plans.single(), PlanStepUi("r7", Sdk.SidecarPersonalPlanStepConfirm, Sdk.SidecarPersonalPlanBackground, "grok", "Grok", "xAI"))
        compose.waitForIdle()
        compose.onNodeWithText(words(R.string.plans_background_title, "Grok")).assertExists()
        compose.onNodeWithText(words(R.string.plans_background_allow)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("background grok true", "proceed r7"), asked)
    }

    @Test
    fun anActThatThisAppHasNoWordsForIsNeverAsked() {
        show(page(plan, PlanStepUi("r1", Sdk.SidecarPersonalPlanStepConfirm, "a later act", "grok", "Grok", "xAI")))
        compose.onNodeWithText(words(R.string.cancel)).assertDoesNotExist()
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun aCodeIsShownWithTheCompanysPage() {
        show(page(plan, PlanStepUi("r2", Sdk.SidecarPersonalPlanStepCode, Sdk.SidecarPersonalPlanConnect, "grok", "Grok", "xAI", code = "WXYZ-1234", address = "https://accounts.example.com/device")))
        compose.onNodeWithText("WXYZ-1234").assertExists()
        compose.onNodeWithText(words(R.string.plans_continue_to, "xAI")).performScrollTo().performClick()
        compose.onNodeWithText(words(R.string.cancel)).performScrollTo().performClick()
        assertEquals(listOf("open https://accounts.example.com/device", "cancel"), asked)
    }

    @Test
    fun whatWentWrongStandsAtItsPlan() {
        show(page(plan, errorId = Sdk.SidecarPersonalPlanErrorNoPermission))
        has(words(R.string.plans_error_no_permission))
        tap(R.string.got_it)
        assertEquals(listOf("clear"), asked)
    }
}
