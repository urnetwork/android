package com.bringyour.network.ui.account.team

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The admin reads which inbox loses its keys before Remove answers a tap. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class TeamMemberRemovalDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun aHeldRemovalWaitsForTheBox() {
        val sent = mutableListOf<Boolean>()
        val plan = TeamRemovalPlan(2, 0, 1, listOf(TeamRemovalInbox("the group inbox: nobody else reads it", holds = true)))
        val removal = TeamMemberRemoval(
            { true }, { it() }, { _, finish -> finish(TeamRemovalAnswer.Planned(plan)) }, { _, lose, _ -> sent += lose }, {},
        )
        val application = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        removal.open(TeamPerson("00000000-0000-0000-0000-000000000010", "alex@example.test", TeamPeopleRole.Member, true, false, false))
        compose.setContent { URNetworkTheme { TeamMemberRemovalDialog(removal) } }
        compose.onNodeWithText("Devices that lose access: 2").assertIsDisplayed()
        compose.onNodeWithText("the group inbox: nobody else reads it").assertIsDisplayed()
        val remove = compose.onNode(hasText("Remove") and hasClickAction())
        remove.assertIsNotEnabled()
        compose.onNodeWithText("I read this. Remove them anyway.").performClick()
        remove.assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf(true), sent)
            assertTrue(removal.busy)
        }
    }
}
