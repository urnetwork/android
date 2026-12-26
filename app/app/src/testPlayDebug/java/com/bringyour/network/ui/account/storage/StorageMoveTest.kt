package com.bringyour.network.ui.account.storage

import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.platform.app.InstrumentationRegistry
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitSaid
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.robolectric.annotation.Config

/** What the page says and offers while a storage moves to URnetwork (owner decisions 1322, 1339, 1341). When each step stands is its sdk controller's test's to cover. */
@Config(qualifiers = WindowSizes.COMPACT)
class StorageMoveTest : ScreenshotTest() {

    private val calls = mutableListOf<String>()
    private var move: Move by mutableStateOf(OFFER)
    private lateinit var view: View

    private val actions = object : StorageMoveActions {
        override fun refresh() { calls += "refresh" }
        override fun start(move: Move, placeKey: String) { calls += "start ${move.planVersion} '$placeKey'" }
        override fun resume(move: Move) { calls += "resume" }
        override fun useMobileData(move: Move) { calls += "mobile data ${move.key}" }
        override fun pauseSession(move: Move) { calls += "pause session ${move.key}" }
        override fun answerRemovedDevice(move: Move, remove: Boolean) { calls += "removed ${move.key} $remove" }
        override fun goOnWithout(move: Move) { calls += "without ${move.planVersion}" }
    }

    private fun show() = compose.setContent {
        view = LocalView.current
        URNetworkTheme {
            StorageMoveFrame(
                StorageMoveUi(PageRead(KitShown(KitBody.Content)), move = move, repos = REPOS),
                SidecarHostState.Online,
                actions,
                onBack = { calls += "back" },
                links = StorageMoveLinks(pay = { calls += "pay '$it'" }, balance = { calls += "balance" }, support = { calls += "support: $it" }, devices = { calls += "devices" }),
            )
        }
    }

    private fun set(next: Move) = compose.runOnIdle { move = next }

    // the list composes only what is in view
    private fun says(text: String) = kitSaid(text).let { matcher ->
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(matcher)
        compose.onNode(matcher).assertExists()
    }

    private fun saysNot(text: String) = compose.onNode(kitSaid(text)).assertDoesNotExist()

    private fun tap(label: String) = compose.onNode(hasText(label) and hasClickAction()).performClick()

    private fun called() = compose.runOnIdle { calls.joinToString().also { calls.clear() } }

    private fun staysOn() = compose.runOnIdle { view.keepScreenOn }

    @Test
    fun whatAPersonSaysYesToIsSaidFirst() {
        show()
        compose.onNodeWithText("Your storage moves to URnetwork first").assertExists()
        says("They’re on this device now")
        says("Your settings and your list of devices move now.")
        saysNot("Another admin")
        says("It takes about 12 min")
        says("Keep URnetwork open on this device until it’s done.")
        says("What’s above that is paid from your credit: about $0.12 a month.")
        says("When your plan ends, what you’ve stored stays readable")
        saysNot("full access")
        saysNot("follows once you open")
        says("The apps can’t move it back to your own devices yet.")
        says("until you choose “Move and continue”, and you pay nothing before your settings have arrived.")
        // it says what moves in words, and lists nothing
        saysNot("photos")
        tap("Move and continue")
        assertEquals("start 7 ''", called())
        tap("Not now")
        assertEquals("back", called())
        set(OFFER.copy(remainingMillis = 0, monthNanoUsd = 0, includedByteCount = 0))
        says("Your mail, sessions and files follow after you’ve paid. You can use everything meanwhile.")
        saysNot("What’s above that")
        saysNot("is included in your plan")
    }

    // the yes gives exactly the devices that stand there full access
    @Test
    fun eachDeviceTheYesIsForIsNamed() {
        show()
        set(
            OFFER.copy(
                needsSecond = true,
                devices = listOf(
                    MoveDevice("this", isThisDevice = true, stateId = Sdk.SidecarStorageMoveDeviceWaiting),
                    MoveDevice("a", "laptop", Sdk.SidecarStorageMoveDeviceWaiting, letsIn = true, pairedAtMillis = DEC_20),
                    MoveDevice("b", "tablet", Sdk.SidecarStorageMoveDeviceNone, letsIn = true),
                    MoveDevice("c", "nas", Sdk.SidecarStorageMoveDeviceWaiting),
                ),
            ),
        )
        says("What’s on laptop follows once you open URnetwork there and agree.")
        says("What’s on nas follows once you open URnetwork there and agree.")
        saysNot("What’s on tablet")
        saysNot("What’s on This device")
        says("laptop gets full access")
        says("Paired on")
        says("tablet gets full access")
        saysNot("nas gets full access")
        says("Another admin has to approve it too.")
    }

    // Pro is paid already, so nothing speaks of a payment or of a Team
    @Test
    fun forProNothingIsPaid() {
        show()
        set(OFFER.copy(planId = Sdk.SidecarStorageMovePlanPro))
        compose.onNodeWithText("Move your storage to URnetwork").assertExists()
        says("Pro includes 10 GB with URnetwork.")
        says("follow right after. It takes about 12 min")
        says("Nothing goes to URnetwork until you choose “Move storage”.")
        saysNot("you pay nothing before")
        saysNot("is included in your plan")
        saysNot("A Team’s settings")
        tap("Move storage")
        assertEquals("start 7 ''", called())
        set(OFFER.copy(planId = Sdk.SidecarStorageMovePlanPro, remainingMillis = 0))
        says("follow right after. You can use everything meanwhile.")
        set(OFFER.copy(planId = Sdk.SidecarStorageMovePlanPro, blockedId = Sdk.SidecarStorageMoveBlockedDevice, blockedName = "nas", canStart = false))
        says("They’re on nas now.")
        says("choose “Move to URnetwork” under Storage.")
    }

    @Test
    fun whereItCantMoveOnlyTheReasonStands() {
        show()
        for ((id, line) in listOf(
            Sdk.SidecarStorageMoveBlockedDevice to "can move it. Open URnetwork there and choose Team again.",
            Sdk.SidecarStorageMoveBlockedOwner to "Only an Owner of this network can move its storage.",
            Sdk.SidecarStorageMoveBlockedUpdate to "Update URnetwork on",
            Sdk.SidecarStorageMoveBlockedLetIn to "into your network first, or remove it.",
            Sdk.SidecarStorageMoveBlockedRepoAdmin to "has to allow this device to move some of your files first.",
            Sdk.SidecarStorageMoveBlockedRoom to "Free up 700 MB on this device first.",
            Sdk.SidecarStorageMoveBlockedBusy to "Another move isn’t finished yet.",
            Sdk.SidecarStorageMoveBlockedConnection to "You’re offline.",
            Sdk.SidecarStorageMoveBlockedServer to "URnetwork doesn’t answer right now.",
            Sdk.SidecarStorageMoveBlockedRefused to "URnetwork can’t take this storage over.",
            "not known yet" to "URnetwork can’t take this storage over.",
        )) {
            set(OFFER.copy(blockedId = id, blockedName = "Mara’s laptop", needByteCount = 700_000_000, canStart = false))
            says(line)
            saysNot("Move and continue")
            saysNot("You pay nothing before")
            saysNot("Keep URnetwork open")
            saysNot("They’re on this device now")
            tap("Retry")
            assertEquals("refresh", called())
        }
        set(OFFER.copy(blockedId = Sdk.SidecarStorageMoveBlockedRoom, canStart = false))
        says("This device is almost full.")
        set(OFFER.copy(blockedId = Sdk.SidecarStorageMoveBlockedRefused, supportId = "refused", canStart = false))
        tap("Contact Support")
        assertEquals("support: The move of my storage to URnetwork stopped on This device. Reason: refused", called())
    }

    // the payment comes after the settings, and before the files
    @Test
    fun onceTheSettingsAreThereThePaymentGoesOn() {
        show()
        set(OFFER.copy(stepId = Sdk.SidecarStorageMoveStepAccount, canStart = false))
        says("Moving your settings and your list of devices")
        set(OFFER.copy(stepId = Sdk.SidecarStorageMoveStepAccount, canStart = false, waitsForId = Sdk.SidecarStorageMoveWaitsForApproval))
        says("Waiting for another admin to approve it.")
        set(OFFER.copy(stepId = Sdk.SidecarStorageMoveStepUnpaid, canStart = false))
        says("stay on this device until you’ve paid for the Team.")
        tap("Continue to payment")
        assertEquals("pay 'team'", called())
    }

    @Test
    fun whatItWaitsForStandsInPlaceOfWhatMoves() {
        show()
        set(MOVING)
        says("notes")
        for ((id, line) in listOf(
            Sdk.SidecarStorageMoveWaitsForConnection to "You’re offline. The move goes on",
            Sdk.SidecarStorageMoveWaitsForUnmetered to "Waiting for Wi-Fi",
            Sdk.SidecarStorageMoveWaitsForRoom to "This device is almost full.",
            Sdk.SidecarStorageMoveWaitsForServer to "It tries again by itself.",
            Sdk.SidecarStorageMoveWaitsForCredit to "Add $1.21, and the move goes on.",
        )) {
            set(MOVING.copy(waitsForId = id, needNanoUsd = 1_204_000_000))
            says(line)
            saysNot("notes")
            saysNot("Use mobile data")
        }
        tap("Add credit")
        assertEquals("balance", called())
        set(MOVING.copy(waitsForId = Sdk.SidecarStorageMoveWaitsForUnmetered, canUseMobileData = true))
        tap("Use mobile data")
        assertEquals("mobile data m", called())
        set(MOVING.copy(waitsForId = Sdk.SidecarStorageMoveWaitsForPayment, planId = Sdk.SidecarStorageMovePlanPro))
        says("Your plan isn’t paid.")
        tap("Continue to payment")
        assertEquals("pay 'pro'", called())
        set(MOVING.copy(waitsForId = Sdk.SidecarStorageMoveWaitsForSession, waitsForName = "fix the build", waitsForCount = 1))
        says("once this session is paused or finished: fix the build")
        set(MOVING.copy(waitsForId = Sdk.SidecarStorageMoveWaitsForSession, waitsForName = "fix the build", waitsForCount = 3))
        says("fix the build and 2 more")
        tap("Pause it")
        assertEquals("pause session m", called())
    }

    // nothing of the second device goes anywhere before the yes on it, which names what is lost by it
    @Test
    fun theSecondDeviceAsksForItsOwnYes() {
        show()
        val ask = MOVING.copy(
            stepId = Sdk.SidecarStorageMoveStepAsk, canStart = true, canPause = false, planVersion = 7,
            trashNames = listOf("draft.md"), reconnectNames = listOf("Hermes"),
        )
        set(ask)
        compose.onNodeWithText("Move this device’s storage to URnetwork too?").assertExists()
        says("then joins what’s already there")
        says("can’t be restored once it has changed over: draft.md.")
        says("Connect these again afterwards: Hermes")
        says("Keep URnetwork open")
        saysNot("notes")
        tap("Move this device’s storage")
        assertEquals("start 7 ''", called())
        tap("Not now")
        assertEquals("back", called())
        set(ask.copy(byteCount = 0, keepOpen = false))
        saysNot("then joins")
        saysNot("Keep URnetwork open")
        set(ask.copy(canStart = false))
        saysNot("Not now")
    }

    // the yes for a whole storage waits for the phone's lock, two presses ask once, and a prompt that is closed does nothing
    @Test
    fun theDevicesLockIsAskedFirst() {
        val answers = mutableListOf<CompletableDeferred<Boolean>>()
        var folders = -1
        val confirmed = ConfirmedMove(actions, CoroutineScope(Dispatchers.Unconfined)) { _, count ->
            folders = count
            CompletableDeferred<Boolean>().also { answers += it }.await()
        }
        for ((act, call) in listOf<Pair<() -> Unit, String>>(
            { confirmed.start(OFFER, "") } to "start 7 ''",
            { confirmed.start(OFFER.copy(stepId = Sdk.SidecarStorageMoveStepAsk), "") } to "start 7 ''",
            { confirmed.goOnWithout(OFFER) } to "without 7",
        )) {
            answers.clear()
            act()
            act()
            assertEquals(1, answers.size)
            answers.last().complete(false)
            assertEquals(emptyList<String>(), calls)
            act()
            answers.last().complete(true)
            assertEquals(listOf(call), calls)
            calls.clear()
        }
        assertEquals(0, folders)
        // the prompt says how much the second yes gives up
        confirmed.goOnWithout(OFFER.copy(left = listOf(MoveLeft("a"), MoveLeft("b", keyless = true))))
        assertEquals(2, folders)
        answers.last().complete(false)
        // a move between two places of the person's own, and what a running one asks, take no more than the press
        answers.clear()
        confirmed.start(OFFER.copy(stepId = Sdk.SidecarStorageMoveStepNew), "nas")
        confirmed.resume(MOVING)
        confirmed.answerRemovedDevice(MOVING, true)
        assertEquals(listOf("start 7 'nas'", "resume", "removed m true"), calls)
        assertEquals(0, answers.size)
    }

    // neither answer is given for the person, and both go on
    @Test
    fun aRemovedDeviceThatStillStandsIsAskedAbout() {
        show()
        set(MOVING.copy(waitsForId = Sdk.SidecarStorageMoveWaitsForRemovedDevice, waitsForName = "old phone"))
        says("old phone is still in your network")
        says("Should it leave your network too?")
        saysNot("notes")
        tap("Remove it")
        assertEquals("removed m true", called())
        tap("Keep it in the network")
        assertEquals("removed m false", called())
    }

    // the person's second device: its part waits, changes over once, and is brought together
    @Test
    fun theSecondDeviceSaysWhatItDoes() {
        show()
        val second = MOVING.copy(
            devices = listOf(
                MoveDevice("this", isThisDevice = true, stateId = Sdk.SidecarStorageMoveDeviceWaiting, waitsForId = Sdk.SidecarStorageMoveWaitsForPayment),
                MoveDevice("a", "phone", Sdk.SidecarStorageMoveDeviceMoving, byteCount = 4_000_000_000, movedByteCount = 1_000_000_000),
                MoveDevice("b", "nas", Sdk.SidecarStorageMoveDeviceWaiting, Sdk.SidecarStorageMoveWaitsForDevice),
                MoveDevice("c", "old laptop", Sdk.SidecarStorageMoveDeviceMoved),
            ),
            trashNames = listOf("draft.md", "todo"), reconnectNames = listOf("Hermes"),
        )
        set(second.copy(phaseId = Sdk.SidecarStorageMovePhaseWait))
        says("follows once your first device’s storage has moved.")
        saysNot("notes")
        says("can’t be restored once it has changed over: draft.md and todo.")
        says("Connect these again afterwards: Hermes")
        says("Starts once you’ve paid")
        says("1.0 GB of 4.0 GB")
        says("Starts once you agree there")
        says("Moved")
        set(second.copy(phaseId = Sdk.SidecarStorageMovePhaseFiles))
        says("notes")
        set(second.copy(phaseId = Sdk.SidecarStorageMovePhaseSwitch))
        says("This device is changing over")
        saysNot("draft.md")
        set(second.copy(phaseId = Sdk.SidecarStorageMovePhaseTogether))
        says("Bringing your sessions, agents and mail together")
        set(second.copy(stepId = Sdk.SidecarStorageMoveStepDone, keptByteCount = 3_000_000, canPause = false))
        says("couldn’t be read or compared and stays on this device")
        says("Connect these again afterwards: Hermes")
        saysNot("draft.md")
        // one device alone is what the page is about already
        set(MOVING.copy(devices = second.devices.take(1)))
        saysNot("Your devices")
    }

    // a phone that sleeps stops the app, and one whose move waits or is over may sleep
    @Test
    fun theScreenStaysOnOnlyWhileThisAppMoves() {
        show()
        assertFalse(staysOn())
        for ((next, on) in listOf(
            MOVING to true,
            MOVING.copy(waitsForId = Sdk.SidecarStorageMoveWaitsForUnmetered) to false,
            MOVING to true,
            MOVING.copy(keepOpen = false, doneByName = "nas") to false,
            OFFER.copy(stepId = Sdk.SidecarStorageMoveStepAccount) to true,
            MOVING.copy(stepId = Sdk.SidecarStorageMoveStepPaused) to false,
            MOVING.copy(stepId = Sdk.SidecarStorageMoveStepDone) to false,
        )) {
            set(next)
            assertEquals(next.stepId, on, staysOn())
        }
    }

    @Test
    fun anotherDeviceSaysWhoMovesIt() {
        show()
        val there = MOVING.copy(doneByName = "nas", heardAtMillis = DEC_20, keepOpen = false, canPause = false, notHereId = Sdk.SidecarStorageMoveNotHereDevice)
        set(there)
        says("does the moving. You can close this.")
        says("Last heard from it:")
        set(there.copy(doneByPhone = true))
        says("does the moving. Keep URnetwork open there.")
        set(there.copy(waitsForId = Sdk.SidecarStorageMoveWaitsForDevice))
        says("Your storage is still moving. It continues when")
        set(there.copy(doneByPhone = true, waitsForId = Sdk.SidecarStorageMoveWaitsForDevice))
        says("and keep it open until your storage has moved.")
        saysNot("does the moving")
        saysNot("Continue without it")
        set(there.copy(waitsForId = Sdk.SidecarStorageMoveWaitsForRoom))
        says("is almost full. Free up some space there, and the move goes on.")
        set(there.copy(stepId = Sdk.SidecarStorageMoveStepPaused))
        says("and keep it open until your storage has moved.")
        set(there.copy(stepId = Sdk.SidecarStorageMoveStepFailed, errorId = MOVE_ERROR_NO_ROOM))
        says("Open URnetwork there to go on.")
        says("What hasn’t moved yet stays on nas and works as before.")
        saysNot("Try again")
    }

    // nothing is asked of the device before the person said yes to what is lost
    @Test
    fun goingOnWithoutTheDeviceAsksFirst() {
        // under a finger no button has the focus
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        show()
        val lost = MOVING.copy(
            stepId = Sdk.SidecarStorageMoveStepLost, doneByName = "sam-phone", doneByPhone = true, heardAtMillis = DEC_20, keepOpen = false, canPause = false,
            notHereId = Sdk.SidecarStorageMoveNotHereDevice,
        )
        set(lost)
        tap("Continue without it")
        compose.onNodeWithText("The move stopped halfway", substring = true).assertExists()
        compose.onNodeWithText("is gone: mail, sessions and files that no other device of yours has.", substring = true).assertExists()
        saysNot("could be missing too")
        compose.onNode(hasText("Keep waiting") and hasClickAction()).assertIsFocused().performClick()
        saysNot("The move stopped halfway")
        assertEquals("", called())
        // only an Owner may
        set(lost.copy(blockedId = Sdk.SidecarStorageMoveBlockedOwner))
        says("Only an Owner of this network can move its storage.")
        saysNot("Continue without it")
    }

    // nothing is given up yet: the same question is the way on once they were on, or are gone
    @Test
    fun whatHasToBeOnFirstIsNamed() {
        show()
        val lost = MOVING.copy(
            stepId = Sdk.SidecarStorageMoveStepLost, doneByName = "sam-phone", doneByPhone = true, heardAtMillis = DEC_20, keepOpen = false, canPause = false,
            notHereId = Sdk.SidecarStorageMoveNotHereDevice,
        )
        set(lost)
        saysNot("Turn these on first")
        set(lost.copy(planVersion = 2, turnOn = listOf(MoveTurnOn("nas", heardAtMillis = DEC_20), MoveTurnOn(phone = true))))
        says("Turn these on first, for a few minutes, or remove those that won’t come back.")
        says("nas")
        says("Unnamed device")
        says("Open URnetwork on it")
        tap("Other devices")
        assertEquals("devices", called())
        tap("Continue without it")
        compose.onNodeWithText("The move stopped halfway", substring = true).assertExists()
        saysNot("Continue without these folders too?")
    }

    @Test
    fun aFailureIsSaidInThePersonsLanguage() {
        show()
        val failed = MOVING.copy(stepId = Sdk.SidecarStorageMoveStepFailed, canPause = false, canResume = true, errorText = "the core's own words")
        for ((id, line) in listOf(
            MOVE_ERROR_NO_ROOM to "There isn’t enough room where it goes",
            MOVE_ERROR_REFUSED to "URnetwork can’t take this storage over.",
            "ANOTHER" to "The move stopped. Nothing is lost.",
        )) {
            set(failed.copy(errorId = id, noRoom = id == MOVE_ERROR_NO_ROOM))
            says(line)
            says("What hasn’t moved yet stays on this device and works as before.")
            saysNot("the core's own words")
        }
        set(failed.copy(supportId = "failed", doneByName = "nas"))
        tap("Contact Support")
        assertEquals("support: The move of my storage to URnetwork stopped on nas. Reason: failed", called())
        tap("Try again")
        assertEquals("resume", called())
    }

    // whoever adds what is said to be missing has added enough
    @Test
    fun whatIsMissingIsRoundedUpToACent() {
        for ((need, said) in listOf(0L to 0L, 1L to 10_000_000L, 10_000_000L to 10_000_000L, 1_204_000_000L to 1_210_000_000L)) {
            assertEquals(said, wholeCents(need))
        }
    }

    private companion object {
        // at noon UTC
        const val DEC_20 = 1_797_768_000_000

        val OFFER = Move(
            "m", Sdk.SidecarStorageMoveStepOffer, MovePlace("p", Sdk.SidecarStorageStoreIsland, ""),
            MovePlace(Sdk.SidecarStorageMoveToHosted, Sdk.SidecarStorageStoreHosted, ""), planVersion = 7, repoCount = 3, byteCount = 6_000_000_000,
            remainingMillis = 720_000, includedByteCount = 10_000_000_000, monthNanoUsd = 120_000_000, keepOpen = true, canStart = true,
            planId = Sdk.SidecarStorageMovePlanTeam, reasonId = MOVE_REASON_UPGRADE,
        )
        val MOVING = OFFER.copy(
            stepId = Sdk.SidecarStorageMoveStepMoving, canStart = false, canPause = true, movedRepoCount = 1, movedByteCount = 2_000_000_000, nowRepoName = "notes",
        )
        val REPOS = KitWindow(listOf(MoveRepo("r", "photos", stateId = Sdk.SidecarStorageMoveRepoWaiting, byteCount = 4_000_000_000)), KitNewest.First)
    }
}
