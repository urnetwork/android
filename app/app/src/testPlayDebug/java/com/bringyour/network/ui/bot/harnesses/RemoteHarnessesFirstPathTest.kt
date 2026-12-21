package com.bringyour.network.ui.bot.harnesses

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.sessions.BotHarnessSummary
import com.bringyour.network.ui.bot.sessions.BotHarnessesFrame
import com.bringyour.network.ui.bot.sessions.BotSessionListActions
import com.bringyour.network.ui.bot.sessions.BotSessionListUi
import com.bringyour.network.ui.bot.sessions.BotSessionPart
import com.bringyour.network.ui.bot.sessions.BotSessionRow
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.WindowLayout
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T2's first path past the sdk: the answers ListForMember gives (the shapes
 * of sdk/sidecar_remote_harnesses_member_test.go's and the root's
 * TestRemoteHarnessesForMemberViewsTheRoster), decoded, read through the
 * ScreenModel over a controller that answers them, and drawn in T2's frame in
 * the Android theme: each device with its name and state, no control that
 * attaches, the coming lines, and the refused read's Retry.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w411dp-h800dp")
class RemoteHarnessesFirstPathTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun useReducedMotion() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(application.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    @Test
    fun theSdksDevicesAreDrawnWithTheirStatesAndNothingThatAttaches() {
        val model = read(
            """{"harnesses":[""" +
                """{"id":"device:0190d6b2-0d6f-7000-8000-000000000001","name":"desk","kind":"device","state":"unknown","reach":"unknown"},""" +
                """{"id":"device:0190d6b2-0d6f-7000-8000-000000000002","name":"","kind":"device","state":"unknown","reach":"unknown"}""" +
                """],"not_built":["enclaves","probe","reach","agents"]}""",
        )
        assertEquals(RemoteHarnessesStatus.Loaded, model.ui.status)
        show(model)
        compose.onNodeWithText("Your other devices").assertIsDisplayed()
        compose.onNodeWithText("desk").assertIsDisplayed()
        compose.onNodeWithText("Unnamed device").assertIsDisplayed()
        compose.onAllNodes(hasText("Status unknown")).assertCountEquals(2)
        val hint = compose.onNodeWithText("Open Sessions to join an active session.")
        hint.assertIsDisplayed()
        hint.assertHasNoClickAction()
        // enclaves are not in the sdk's list yet: their row stays coming
        compose.onNodeWithText("Your enclaves").assertIsDisplayed()
        // no row attaches, switches or opens anything
        compose.onNodeWithText("desk").assertHasNoClickAction()
        compose.onNodeWithText("Unnamed device").assertHasNoClickAction()
        compose.onAllNodes(hasText("Retry")).assertCountEquals(0)
        compose.onNodeWithText("Create remote harness").assertIsDisplayed()
    }

    @Test
    fun anEmptyListSaysSo() {
        show(read("""{"harnesses":[],"not_built":["enclaves","probe","reach","agents"]}"""))
        compose.onNodeWithText("None of your other devices is running ur.").assertIsDisplayed()
        compose.onAllNodes(hasText("Status unknown")).assertCountEquals(0)
    }

    @Test
    fun aRefusalClearsTheRowsAndOffersRetry() {
        val controller = Controller("""{"refusal":{"code":"refused"}}""")
        val refused = read(controller)
        assertEquals(RemoteHarnessesStatus.Refused, refused.ui.status)
        show(refused)
        compose.onNodeWithText("Your other devices can't be listed for this account right now.").assertIsDisplayed()
        compose.onNodeWithText("Retry").performClick()
        compose.runOnIdle { assertEquals(2, controller.reads) }
    }

    private fun read(json: String): RemoteHarnessesScreenModel = read(Controller(json))

    private fun read(controller: Controller): RemoteHarnessesScreenModel {
        val model = RemoteHarnessesScreenModel(post = { it() })
        model.setSource(SidecarHostState.Online, controller)
        model.show()
        return model
    }

    private fun show(model: RemoteHarnessesScreenModel) {
        compose.setContent {
            CompositionLocalProvider(LocalWindowLayout provides WindowLayout(411f, 800f, tabletop = false, hinge = null)) {
                URNetworkTheme {
                    Box(Modifier.width(411.dp)) {
                        BotHarnessesFrame(
                            ui = BotSessionListUi(harness = BotSessionPart.Ready(BotHarnessSummary(open = true, agentCount = 1, working = false))),
                            actions = noActions,
                            onBack = {},
                            onCreate = {},
                            remote = model.ui,
                            remoteActions = model,
                        )
                    }
                }
            }
        }
    }

    /** Answers every read at once with the decoded [json], counting the reads. */
    private class Controller(private val json: String) : RemoteHarnessesController {
        var reads = 0

        override val current: Boolean get() = true
        override val runnable: Boolean get() = true

        override fun read(request: RemoteHarnessesRequest, answer: (RemoteHarnessesRead) -> Unit) {
            reads += 1
            answer(decodeRemoteHarnesses(json))
        }
    }

    private val noActions = object : BotSessionListActions {
        override fun retry() = Unit
        override fun choose(row: BotSessionRow) = Unit
        override fun toggleModels() = Unit
        override fun chooseModel(name: String) = Unit
        override fun dismissSwitch() = Unit
        override fun switch() = Unit
    }
}
