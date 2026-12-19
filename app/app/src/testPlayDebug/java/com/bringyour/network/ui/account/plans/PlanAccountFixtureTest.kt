package com.bringyour.network.ui.account.plans

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class PlanAccountFixtureTest {
    @get:Rule val compose = createComposeRule()

    private fun show(step: PlanStep, actions: PlansActions = PlansActions()) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        compose.setContent { URNetworkTheme { PlanStepDialog(step, actions) } }
    }

    @Test
    fun twoNamedAccountsNeedTheirOwnConfirmation() {
        var approved = 0
        val change = PlanSignIn.ChangeAccount("First", "Second") { approved++ }
        show(PlanStep.Sending(PlanProvider.CHATGPT, PlanAct.CONNECT, change))
        compose.onNodeWithText("Current account · First").assertExists()
        compose.onNodeWithText("New account · Second").assertExists()
        assertEquals(0, approved)
        compose.onNodeWithText("Replace").performClick()
        compose.runOnIdle { assertEquals(1, approved) }
    }

    @Test
    fun theSdkNoticeIsShownExactlyBeforeTerms() {
        var read = 0
        val current = "Synthetic Grok warning"
        show(PlanStep.Notice(PlanProvider.GROK, PlanAct.CONNECT, current), PlansActions(noticeRead = { read++ }))
        compose.onNodeWithText(current).assertExists()
        assertEquals(0, read)
        compose.onNodeWithText("Continue").performClick()
        compose.runOnIdle { assertEquals(1, read) }
    }
}
