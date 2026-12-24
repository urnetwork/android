package com.bringyour.network.ui.bot.run

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.rememberKitWindowState
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The line that says how long a run waited goes to what it waited on, while that is still in the thread (T1). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class WaitedLineTest {
    @get:Rule
    val compose = createComposeRule()

    private val push = BotThreadRow("a:c1", 1, Sdk.SidecarThreadTool, part = BotThreadTool("bash", "git push origin main", state = "done", callId = "c1"))
    private val between = List(40) { BotThreadRow("a:$it", 1, Sdk.SidecarThreadAnswer) }

    private fun waited(callId: String) =
        BotThreadRow("a:w", 1, Sdk.SidecarThreadLine, untrusted = true, part = BotThreadLine(Sdk.SidecarThreadLineWaited, "your approval to push", callId, 240_000, waitCause = "approval"))

    private fun thread(rows: List<BotThreadRow>) = compose.setContent {
        URNetworkTheme {
            Box(Modifier.size(360.dp, 640.dp)) {
                val state = rememberKitWindowState()
                KitWindowList(KitWindow(rows, KitNewest.Last), failed = "", onOlder = {}, onNewer = {}, state = state, onCard = false) {
                    BotThreadRowContent(it, "Answer ${it.key}", rememberCallLinks(object : BotThreadLinks {}, state, rows)) { null }
                }
            }
        }
    }

    @Test
    fun aTapGoesToTheCallItWaitedOn() {
        thread(listOf(push) + between + waited("c1"))
        // only our own sentence: nothing of the other's text, and no word that there is any
        compose.onNodeWithText("Waited 4 min for an approval").performClick()
        compose.onNodeWithText("git push origin main", substring = true).assertIsDisplayed()
    }

    @Test
    fun aCallThatIsGoneIsNoTarget() {
        thread(between + waited("c1"))
        compose.onNodeWithText("Waited 4 min for an approval").assertIsDisplayed().assertHasNoClickAction()
    }
}
