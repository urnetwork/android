package com.bringyour.network.ui.bot.run

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.connections.Connection
import com.bringyour.network.ui.settings.connections.ConnectionFeature
import com.bringyour.network.ui.settings.connections.ConnectionsActions
import com.bringyour.network.ui.settings.connections.ConnectionsFrame
import com.bringyour.network.ui.settings.connections.ConnectionsUi
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** An agent's request for a service says what it wants, and leads to where the person connects it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w480dp-h1600dp")
class BotRunConnectTest {
    @get:Rule val compose = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val called = mutableListOf<String>()
    private val actions = object : BotRunRequestActions {
        override fun cancel(key: String) {
            called += "cancel $key"
        }
    }
    private val calendar = AskedService(
        "google", "calendar_read calendar_write", "Google", features = listOf("Read your calendar", "Change events"), reason = "To find **a free hour**", tainted = true,
    )
    private val request = BotRunRequest("c1", 1, Sdk.SidecarRunRequestConnect, canCancel = true, connect = calendar)

    private fun words(id: Int, vararg args: Any) = app.getString(id, *args)
    private fun button(id: Int) = compose.onNode(hasText(words(id)) and hasClickAction())

    @Test
    fun theRequestSaysWhatForAndWhy() {
        compose.setContent { URNetworkTheme { BotRunRequestCard(request, actions, openService = { called += "${it.serviceId} ${it.featureIds}" }) } }
        compose.onNodeWithText(words(R.string.bot_run_connect_title, "Google")).assertExists()
        compose.onNodeWithText(words(R.string.private_outside)).assertExists()
        for (feature in calendar.features) compose.onNodeWithText(feature).assertExists()
        compose.onNodeWithText(words(R.string.approval_field_agent_reason)).assertExists()
        // the agent's words are text and no markup
        compose.onNodeWithText("To find **a free hour**").assertExists()
        button(R.string.connect).performClick()
        button(R.string.bot_run_not_now).performClick()
        compose.runOnIdle { assertEquals(listOf("google calendar_read calendar_write", "cancel c1"), called) }
    }

    @Test
    fun moreOfAConnectionNamesTheConnection() {
        val more = request.copy(connect = calendar.copy(connection = "Work", tainted = false))
        compose.setContent { URNetworkTheme { BotRunRequestCard(more, actions, openService = { called += it.connection }) } }
        compose.onNodeWithText(words(R.string.bot_run_connect_more, "Work")).assertExists()
        compose.onAllNodesWithText(words(R.string.private_outside)).assertCountEquals(0)
        button(R.string.add).performClick()
        compose.runOnIdle { assertEquals(listOf("Work"), called) }
    }

    @Test
    fun oneThatDoesNotReadCanBeDeclined() {
        compose.setContent { URNetworkTheme { BotRunRequestCard(request.copy(connect = null), actions, openService = { called += "opened" }) } }
        compose.onNodeWithText(words(R.string.bot_run_request_elsewhere), substring = true).assertExists()
        compose.onAllNodesWithText(words(R.string.connect)).assertCountEquals(0)
        button(R.string.cancel).performClick()
        compose.runOnIdle { assertEquals(listOf("cancel c1"), called) }
    }

    /** The connection that the agent wants more of opens once it is read. */
    @Test
    fun theConnectionItWantsMoreOfOpensOnce() {
        val content = PageRead(KitShown(KitBody.Content))
        val work = Connection(
            "k1", "Work", "google", "Google", stateId = Sdk.SidecarConnectionActive, features = listOf(ConnectionFeature("calendar_write", "Change events", canAdd = true)),
        )
        val read = ConnectionsUi(content, KitWindow(listOf(work), KitNewest.First), canConnect = true, servicesRead = content)
        var ui by mutableStateOf(read.copy(rows = KitWindow(emptyList(), KitNewest.First)))
        compose.setContent { URNetworkTheme { ConnectionsFrame(ui, SidecarHostState.Online, object : ConnectionsActions {}, onBack = {}, askedLabel = "Work") } }
        compose.onAllNodesWithText("Change events").assertCountEquals(0)
        compose.runOnIdle { ui = read }
        compose.waitForIdle()
        compose.onNodeWithText("Change events").assertExists()
    }
}
