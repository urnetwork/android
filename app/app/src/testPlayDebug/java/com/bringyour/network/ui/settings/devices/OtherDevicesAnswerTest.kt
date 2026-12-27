package com.bringyour.network.ui.settings.devices

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Other devices: whether the person still has a device decides what still counts, so the page chooses no answer for them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w412dp-h915dp")
class OtherDevicesAnswerTest {
    @get:Rule
    val compose = createComposeRule()

    private val asked = mutableListOf<String>()
    private val actions = object : OtherDevicesActions {
        override fun answer(reasonId: String) {
            asked += "answer $reasonId"
        }

        override fun preview() {
            asked += "preview"
        }

        override fun previewAgain() {
            asked += "again"
        }

        override fun back() {
            asked += "back"
        }

        override fun keep(keepId: String) {
            asked += "keep $keepId"
        }

        override fun revoke(revocation: RevocationUi) {
            asked += "revoke ${revocation.version} ${revocation.lossId}"
        }
    }
    private val question = RevocationUi(1, "one", "Old phone", Sdk.SidecarRevokeStepReason)
    private var revocation = mutableStateOf(question)

    private fun show(first: RevocationUi) {
        revocation.value = first
        compose.setContent {
            URNetworkTheme {
                OtherDevicesFrame(
                    OtherDevicesUi(PageRead(KitShown(KitBody.Content)), KitWindow(emptyList(), KitNewest.First), revocation.value),
                    SidecarHostState.Online, actions, onBack = {},
                )
            }
        }
    }

    @Test
    fun noAnswerIsChosenAndNothingGoesOnWithoutOne() {
        show(question)
        compose.onNodeWithText(GONE).assertIsNotSelected()
        compose.onNodeWithText(HAVE).assertIsNotSelected()
        compose.onNodeWithText(CONTINUE).assertIsNotEnabled().performClick()
        assertEquals(emptyList<String>(), asked)

        compose.onNodeWithText(HAVE).performClick()
        compose.onNodeWithText(GONE).performClick()
        assertEquals(listOf("answer ${Sdk.SidecarRevokeLost}", "answer ${Sdk.SidecarRevokeCompromise}"), asked)
    }

    @Test
    fun lostOrStolenAsksSinceWhenAndTheOtherDoesNot() {
        show(question.copy(reasonId = Sdk.SidecarRevokeCompromise))
        compose.onNodeWithText(GONE).assertIsSelected()
        compose.onNodeWithText(SINCE_WHEN).assertExists()
        compose.onNodeWithText(CONTINUE).assertIsNotEnabled()

        revocation.value = question.copy(reasonId = Sdk.SidecarRevokeLost, canPreview = true)
        compose.onNodeWithText(HAVE).assertIsSelected()
        compose.onNodeWithText(SINCE_WHEN).assertDoesNotExist()
        compose.onNodeWithText(CONTINUE).assertIsEnabled().performClick()
        assertEquals(listOf("preview"), asked)
    }

    @Test
    fun thePlanSaysWhetherTheDevicesAppIsSignedOutToo() {
        // the answer decides it, so the question says nothing of it
        show(question.copy(reasonId = Sdk.SidecarRevokeLost))
        compose.onNode(hasText(SIGNED_OUT, substring = true)).assertDoesNotExist()
        val plan = question.copy(stepId = Sdk.SidecarRevokeStepPlan, reasonId = Sdk.SidecarRevokeLost)
        for ((hint, line) in listOf(Sdk.SidecarSignOutHintEnds to SIGNED_OUT, Sdk.SidecarSignOutHintUnless to UNLESS)) {
            revocation.value = plan.copy(signOutHintId = hint)
            compose.onNode(hasText(line, substring = true)).assertExists()
        }
        for (hint in listOf(Sdk.SidecarSignOutHintNone, "one that this build doesn't know")) {
            revocation.value = plan.copy(signOutHintId = hint)
            compose.onNode(hasText(SIGNED_OUT, substring = true)).assertDoesNotExist()
        }
    }

    /** What everyone may lose with the device stands in its plan by name, with what to do first. */
    @Test
    fun thePlanNamesWhatLosesItsKeysWithTheDevice() {
        val rows = listOf(
            RevokeLine("a", Sdk.SidecarRevokeEffectLose, "inbox", "", "0a", inboxId = Sdk.SidecarInboxKindGroup, keysId = Sdk.SidecarInboxKeysNobody),
            RevokeLine("b", Sdk.SidecarRevokeEffectLose, "moved", "Plans", "0b", inboxId = Sdk.SidecarInboxKindMoved, keysId = Sdk.SidecarInboxKeysUnread),
        )
        show(
            question.copy(
                stepId = Sdk.SidecarRevokeStepPlan, reasonId = Sdk.SidecarRevokeLost,
                plan = KitWindow(rows, KitNewest.First), counts = mapOf(Sdk.SidecarRevokeEffectLose to 2L),
            ),
        )
        for (line in listOf("May be lost with this device", "A shared inbox", "Nobody else reads it", "Plans", "Nobody who stays manages it")) {
            compose.onNode(hasText(line, substring = true)).assertExists()
        }
    }

    @Test
    fun aRemovedDeviceIsReportedWithoutTheQuestion() {
        show(question.copy(removed = true, reasonId = Sdk.SidecarRevokeCompromise))
        compose.onNodeWithText("It was lost or stolen").assertExists()
        compose.onNodeWithText(SINCE_WHEN).assertExists()
        compose.onNodeWithText(HAVE).assertDoesNotExist()
    }

    @Test
    fun anotherDeviceIsNamedOnlyWhereOneCanRemoveIt() {
        val refused = question.copy(
            stepId = Sdk.SidecarRevokeStepRefused, reasonId = Sdk.SidecarRevokeCompromise, refusalId = Sdk.SidecarCodeRevokeParksSelf,
        )
        show(refused)
        compose.onNode(hasText("another device", substring = true)).assertDoesNotExist()
        revocation.value = refused.copy(anotherCanRevoke = true)
        compose.onNode(hasText("remove it from another device", substring = true)).assertExists()
    }

    @Test
    fun theFilesThatWouldNoLongerOpenAreShownAndNamedInTheAnswer() {
        val loses = question.copy(
            stepId = Sdk.SidecarRevokeStepPlan, reasonId = Sdk.SidecarRevokeCompromise, heldAtMillis = 1_797_552_000_000, canRevoke = true,
            keepsFromMillis = 1_797_638_400_000, lossId = "ab12", lostProjects = 3, lostVaults = 1, lossHintId = Sdk.SidecarRevokeLossHintLater,
        )
        show(loses)
        compose.onNodeWithText("These files would no longer open").assertExists()
        compose.onNodeWithText("Projects").assertExists()
        compose.onNodeWithText("Vaults").assertExists()
        // nothing of what isn't lost
        compose.onNodeWithText("Agents, programs and mail").assertDoesNotExist()
        compose.onNode(hasText("Did you still have it after the move?", substring = true)).assertExists()
        compose.onNodeWithText("Choose another time").performClick()
        assertEquals(listOf("back"), asked)

        // the button says what it does, and asks once more
        compose.onNodeWithText(LOSE).performClick()
        assertEquals(listOf("back"), asked)
        compose.onAllNodesWithText(LOSE).onLast().performClick()
        assertEquals(listOf("back", "revoke 1 ab12"), asked)
    }

    @Test
    fun anAlarmsAnswerNamesNoLaterTime() {
        show(
            question.copy(
                stepId = Sdk.SidecarRevokeStepPlan, reasonId = Sdk.SidecarRevokeCompromise, canRevoke = true, lossId = "ab12", lostProjects = 1,
                lossHintId = Sdk.SidecarRevokeLossHintForeign,
            ),
        )
        compose.onNodeWithText("If you didn’t add this device, these aren’t your files.").assertExists()
        compose.onNodeWithText("Choose another time").assertDoesNotExist()
    }

    @Test
    fun keepingItsNotesAndSettingsIsAskedWithNeitherAnswerChosen() {
        val asks = question.copy(stepId = Sdk.SidecarRevokeStepPlan, reasonId = Sdk.SidecarRevokeLost, asksKeep = true, keepAtMillis = 1_797_552_000_000)
        show(asks)
        compose.onNodeWithText("Keep the notes and settings from Old phone?").assertExists()
        compose.onNodeWithText("Keep").assertIsNotSelected().performClick()
        compose.onNodeWithText("Don’t keep").assertIsNotSelected()
        compose.onNodeWithText(REVOKE).assertIsNotEnabled()
        assertEquals(listOf("keep ${Sdk.SidecarRevokeKeepAll}"), asked)

        revocation.value = asks.copy(keepId = Sdk.SidecarRevokeKeepAll, canRevoke = true)
        compose.onNodeWithText("Keep").assertIsSelected()
        compose.onNodeWithText(REVOKE).assertIsEnabled()

        // what couldn't be read can only be left, or read again
        revocation.value = asks.copy(keepUnread = true)
        compose.onNodeWithText("Keep").assertDoesNotExist()
        compose.onNodeWithText("Don’t keep").assertExists()
        compose.onNodeWithText("Try again").performClick()
        assertEquals("again", asked.last())
    }

    @Test
    fun lostOrStolenIsNeverAskedToKeepAnything() {
        show(question.copy(stepId = Sdk.SidecarRevokeStepPlan, reasonId = Sdk.SidecarRevokeCompromise, canRevoke = true))
        compose.onNode(hasText("Keep the notes", substring = true)).assertDoesNotExist()
        compose.onNodeWithText(REVOKE).assertIsEnabled()
    }

    @Test
    fun whatWasNotKeptIsNamed() {
        compose.setContent {
            URNetworkTheme {
                OtherDevicesFrame(
                    OtherDevicesUi(
                        PageRead(KitShown(KitBody.Content)),
                        KitWindow(listOf(OtherDevice("one", "Old phone", Sdk.SidecarDeviceRevoked, 0, canRevoke = false, notKept = true)), KitNewest.First),
                        outcomeId = Sdk.SidecarRevokeOutcomeDone, outcomeName = "Old phone", outcomeKeptId = Sdk.SidecarRevokeKeptAll,
                        outcomeSetAgain = listOf(Sdk.SidecarSettingApprovals),
                    ),
                    SidecarHostState.Online, actions, onBack = {},
                )
            }
        }
        compose.onNodeWithText("Its notes and settings are yours now.").assertExists()
        compose.onNodeWithText("Automatic approvals").assertExists()
        compose.onNode(hasText("another removal of it came first", substring = true)).assertExists()
    }

    /** A browser that wasn't open for long comes a moment after the others, with a state that this app has no word of its own for. */
    @Test
    fun aBrowserThatIsNoLongerOpenedJoinsTheListAndCanBeRemoved() {
        val laptop = OtherDevice("one", "Laptop", Sdk.SidecarDeviceLive, 0, canRevoke = true)
        val browser = OtherDevice("two", "Browser at work", "stale", 0, canRevoke = true)
        var devices by mutableStateOf(listOf(laptop))
        val chosen = mutableListOf<String>()
        compose.setContent {
            URNetworkTheme {
                OtherDevicesFrame(
                    OtherDevicesUi(PageRead(KitShown(KitBody.Content)), KitWindow(devices, KitNewest.First)), SidecarHostState.Online,
                    object : OtherDevicesActions {
                        override fun choose(device: OtherDevice) {
                            chosen += device.key
                        }
                    },
                    onBack = {},
                )
            }
        }
        // the list waits for no other
        compose.onNodeWithText("Laptop").assertExists()
        compose.onNodeWithText("Inactive").assertDoesNotExist()

        devices = listOf(laptop, browser)
        compose.onNodeWithText("Laptop").assertExists()
        compose.onNode(hasText("Browser at work") and hasText("Inactive") and hasClickAction()).performClick()
        assertEquals(listOf("two"), chosen)
    }

    @Test
    fun aTimeThatNobodyChoseLosesNoFiles() {
        val day = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 20, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val hour = 3_600_000L
        // nothing to lose, or it was brought in before that day, or after it
        for (from in listOf(0, day - hour, day, day + 25 * hour)) assertEquals(day, firstHeldMillis(day, from))
        // on that day, the picker's next minute
        assertEquals(day + 14 * hour, firstHeldMillis(day, day + 14 * hour))
        assertEquals(day + 14 * hour + 60_000, firstHeldMillis(day, day + 14 * hour + 1))
    }

    private companion object {
        const val LOSE = "Remove it and lose these files"
        const val REVOKE = "Revoke"
        const val GONE = "Lost or stolen"
        const val HAVE = "I still have it"
        const val SIGNED_OUT = "signed out of URnetwork"
        const val UNLESS = "unless you’ve set up Sidecar there again"
        const val SINCE_WHEN = "When did you last have this device?"
        const val CONTINUE = "Continue"
    }
}
