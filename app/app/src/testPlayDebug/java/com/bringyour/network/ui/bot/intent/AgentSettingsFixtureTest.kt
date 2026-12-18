package com.bringyour.network.ui.bot.intent

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class AgentSettingsFixtureTest {
    @get:Rule val compose = createComposeRule()

    private val personal = AgentPreferences(
        Instructions("Use metric", "f85f1928-c30d-4871-91a5-d452d715b2ae", 8192),
        Parallel("auto", "auto"),
        Deadlines(60, 240, true),
    )
    private val policy = FinishPolicy("demo", "main", "origin", "example.test/demo", "pull_request", true)
    private val open = OpenWorkPreferences(Digest(null), listOf(policy), listOf("/private/work"))
    private val page = mutableStateOf<SettingsPage>(SettingsPage.Ready(personal, open, emptyList()) { true })
    private val sent = mutableListOf<SettingsChange>()

    private fun show() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        compose.setContent {
            URNetworkTheme {
                AgentSettingsPage(page.value, {}, {}) { shown, change ->
                    assertTrue(shown === page.value)
                    sent.add(change)
                }
            }
        }
    }

    @Test
    fun exactTextRequiresSeparateConfirmationAndDisappearsOnSwitch() {
        show()
        compose.onNodeWithText("Use metric").performTextReplacement("Use decimals")
        compose.onAllNodesWithText("Save")[0].performScrollTo().performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
        compose.onAllNodesWithText("Save")[0].performClick()
        compose.onNode(hasText("Save") and hasAnyAncestor(isDialog())).performClick()
        compose.runOnIdle {
            assertEquals(SettingsChange.Personal(PreferenceChange.Edit("Use decimals")), sent.single())
            page.value = SettingsPage.Unavailable
        }
        compose.onNodeWithText("Use decimals").assertDoesNotExist()
        compose.onNodeWithText("/private/work").assertDoesNotExist()
        compose.onNodeWithText("Retry").assertExists()
    }

    @Test
    fun noImplicitFolderAccessAndOnlyTheChosenPolicyCanBeRevoked() {
        show()
        compose.onNodeWithText("Add folder").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Revoke").performScrollTo().performClick()
        compose.onNode(hasText("origin → example.test/demo") and hasAnyAncestor(isDialog())).assertExists()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
        compose.onNode(hasText("Save") and hasAnyAncestor(isDialog())).performClick()
        compose.runOnIdle {
            assertEquals(SettingsChange.Open(OpenWorkChange.Revoke(policy)), sent.single())
        }
    }

    @Test
    fun pendingChangeDoesNotSurviveAnEnrollmentSwitch() {
        show()
        compose.onNodeWithText("Remove").performScrollTo().performClick()
        compose.onNodeWithText("Cancel").assertExists()
        compose.runOnIdle { page.value = SettingsPage.Loading }
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        compose.onNodeWithText("/private/work").assertDoesNotExist()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
    }
}
