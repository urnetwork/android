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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.robolectric.annotation.Config

/** What the page says and offers while a storage moves to URnetwork (owner decision 1322). When each step stands is its sdk controller's test's to cover. */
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
                links = StorageMoveLinks(buyTeam = { calls += "buy" }, balance = { calls += "balance" }),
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
        says("Yours are on this device now")
        says("Your settings and your list of devices move now.")
        saysNot("Another admin")
        says("It takes about 12 min")
        says("Keep URnetwork open on this device until it’s done.")
        says("about $0.12 a month")
        says("The apps can’t move it back to your own devices yet.")
        says("You pay nothing before your settings have arrived.")
        // it says what moves in words, and lists nothing
        saysNot("photos")
        tap("Move and continue")
        assertEquals("start 7 ''", called())
        tap("Not now")
        assertEquals("back", called())
        // a device whose own storage stays is named before anything moves
        set(OFFER.copy(stayNames = listOf("laptop", "nas"), needsSecond = true))
        says("laptop keeps its own mail, sessions and files.")
        says("nas keeps its own mail, sessions and files.")
        says("Another admin has to approve it too.")
        set(OFFER.copy(remainingMillis = 0, monthNanoUsd = 0))
        says("Your mail, sessions and files follow after you’ve paid. You can use everything meanwhile.")
        saysNot("a month for")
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
            tap("Retry")
            assertEquals("refresh", called())
        }
        set(OFFER.copy(blockedId = Sdk.SidecarStorageMoveBlockedRoom, canStart = false))
        says("This device is almost full.")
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
        assertEquals("buy", called())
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
        saysNot("Try again")
    }

    // nothing is asked of the device before the person said yes to what is lost
    @Test
    fun goingOnWithoutTheDeviceAsksFirst() {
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
            saysNot("the core's own words")
        }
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
            remainingMillis = 720_000, monthNanoUsd = 120_000_000, keepOpen = true, canStart = true, reasonId = MOVE_REASON_UPGRADE,
        )
        val MOVING = OFFER.copy(
            stepId = Sdk.SidecarStorageMoveStepMoving, canStart = false, canPause = true, movedRepoCount = 1, movedByteCount = 2_000_000_000, nowRepoName = "notes",
        )
        val REPOS = KitWindow(listOf(MoveRepo("r", "photos", stateId = Sdk.SidecarStorageMoveRepoWaiting, byteCount = 4_000_000_000)), KitNewest.First)
    }
}
