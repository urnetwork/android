package com.bringyour.network.ui.account.team

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The question before a Team is deleted. Which name counts and that it is sent once is the controller's, and tested there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class TeamDeletionFixtureTest {
    @get:Rule val compose = createComposeRule()
    private var deletion by mutableStateOf(
        TeamDeletionUi(
            id = 1, stateId = Sdk.SidecarTeamStepConfirm, networkId = "00000000-0000-4000-8000-000000000001",
            networkName = "North Fleet", canConfirm = false, error = null,
        ),
    )
    private val names = mutableListOf<String>()
    private var sends = 0
    private var backups = 0

    @Before
    fun open() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        compose.setContent {
            URNetworkTheme {
                TeamDeletionQuestion(
                    deletion = deletion,
                    needsBackup = true,
                    onBackUp = { backups += 1 },
                    onName = { names += it },
                    onCancel = {},
                    onConfirm = { sends += 1 },
                )
            }
        }
    }

    @Test
    fun theButtonWaitsForTheControllerToTakeTheName() {
        compose.onNodeWithText("Deleting North Fleet", substring = true).assertIsDisplayed()
        val send = compose.onNode(hasText("Delete Team") and hasClickAction())
        send.assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextReplacement("North Fleet")
        compose.runOnIdle {
            assertEquals("North Fleet", names.last())
            deletion = deletion.copy(canConfirm = true)
        }
        send.assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, sends) }
    }

    @Test
    fun theUnsavedKeyIsOfferedAWayOutFirst() {
        compose.onNodeWithText("Back up first").performClick()
        compose.runOnIdle {
            assertEquals(1, backups)
            assertTrue(names.isEmpty())
            assertEquals(0, sends)
        }
    }
}
