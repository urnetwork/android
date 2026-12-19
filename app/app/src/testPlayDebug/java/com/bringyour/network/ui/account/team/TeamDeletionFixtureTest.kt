package com.bringyour.network.ui.account.team

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class TeamDeletionFixtureTest {
    @get:Rule val compose = createComposeRule()
    private val target = TeamDeleteTarget(
        Any(), "00000000-0000-0000-0000-000000000001", "North Fleet", "00000000-0000-0000-0000-000000000002",
    )
    private val sends = mutableListOf<TeamDeleteTarget>()
    private var backup = false
    private val deletion = TeamDeletion({ true }, { it() }) { owner, _, finish ->
        sends += owner
        finish(null)
    }

    @Before
    fun open() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        deletion.observe(target)
        deletion.open()
        compose.setContent {
            URNetworkTheme {
                deletion.prompt?.let { request ->
                    val review = com.bringyour.network.ui.wallet.PayoutKeyDeletion(target.networkId, byteArrayOf(1), true)
                    TeamDeletionConfirmation(deletion, request, review) {
                        deletion.cancel()
                        backup = true
                    }
                }
            }
        }
    }

    @Test
    fun exactNameOnTheTeamDialogSendsOnlyTheDisplayedTuple() {
        compose.onNodeWithText("Deleting North Fleet", substring = true).assertIsDisplayed()
        val send = compose.onNode(hasText("Delete Team") and hasClickAction())
        send.assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextReplacement("north fleet")
        send.assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextReplacement("North Fleet")
        send.assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf(target), sends)
            assertNull(deletion.prompt)
        }
    }

    @Test
    fun backUpFirstRetiresThePromptWithoutDeleting() {
        compose.onNodeWithText("Back up first").performClick()
        compose.runOnIdle {
            assertTrue(backup)
            assertTrue(sends.isEmpty())
            assertNull(deletion.prompt)
        }
    }
}
