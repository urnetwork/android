package com.bringyour.network.ui.account.team

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onNodeWithText
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Test
import org.robolectric.annotation.Config

/** The webhooks' page of a person who is no Owner any more (TM11): it says so, and doesn't wait for them. */
@Config(qualifiers = WindowSizes.COMPACT)
class TeamWebhooksTest : ScreenshotTest() {
    private var ui by mutableStateOf(audit(KitBody.Content, webhooks = PageRead(KitShown(KitBody.Empty))))

    private fun audit(log: KitBody, webhooks: PageRead?) = TeamAuditUi(
        read = PageRead(KitShown(log)),
        events = KitWindow(emptyList(), KitNewest.First),
        webhooksRead = webhooks, webhooks = emptyList(), webhooksReasonId = "", webhooksFull = false, change = null,
    )

    private fun show() = compose.setContent {
        URNetworkTheme { TeamWebhooksFrame(ui, SidecarHostState.Online, object : TeamAuditActions {}, onBack = {}) }
    }

    @Test
    fun aRoleThatLostTheWebhooksIsTold() {
        show()
        compose.onNodeWithText(ROLE).assertDoesNotExist()
        compose.runOnIdle { ui = audit(KitBody.Content, webhooks = null) }
        compose.onNodeWithText(ROLE).assertExists()
        // a log without an event yet is a log all the same
        compose.runOnIdle { ui = audit(KitBody.Empty, webhooks = null) }
        compose.onNodeWithText(ROLE).assertExists()
    }

    @Test
    fun aTeamThatCannotBeReadIsSaidHereToo() {
        ui = audit(KitBody.Failed, webhooks = null)
        show()
        compose.onNodeWithText("The team couldn\u2019t be read.").assertExists()
        compose.onNodeWithText(ROLE).assertDoesNotExist()
    }

    private companion object {
        const val ROLE = "Your role doesn\u2019t include this."
    }
}
