package com.bringyour.network.ui.account.storage

import android.content.Context
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitSaid
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** The move's page draws what the sdk writes, and passes what is pressed on. Which sentence stands when is its sdk controller's test's to cover. */
@Config(qualifiers = WindowSizes.COMPACT)
class StorageMoveTest : ScreenshotTest() {

    private val calls = mutableListOf<String>()
    private var ui: StorageMoveUi by mutableStateOf(shows(StorageMoveSamples.toUs))
    private var enclave: StorageEnclaveUi? by mutableStateOf(null)
    private lateinit var view: View

    private val actions = object : StorageMoveActions {
        override fun press(move: Move, button: StorageButton) { calls += "press ${move.planVersion} '${move.key}' ${button.actionId}" }
        override fun choosePlace(place: MovePlace) { calls += "place ${place.key}" }
    }

    private val enclaveActions = object : StorageEnclaveActions {
        override fun refresh() { calls += "read" }
        override fun unlock() { calls += "unlock" }
        override fun signIn() { calls += "sign in" }
    }

    private fun shows(move: Move, actId: String = "") =
        StorageMoveUi(PageRead(KitShown(KitBody.Content)), move = move, repos = StorageMoveSamples.repos, actId = actId)

    private fun show(move: Move) {
        ui = shows(move)
        compose.setContent {
            view = LocalView.current
            URNetworkTheme {
                StorageMoveFrame(
                    ui, SidecarHostState.Online, actions, onBack = { calls += "back" },
                    links = StorageMoveLinks(
                        plan = { calls += "plan" }, pay = { calls += "pay '$it'" }, balance = { calls += "balance" }, home = { calls += "home" },
                        takeout = { calls += "takeout" }, export = { calls += "export" }, support = { calls += "support: $it" }, devices = { calls += "devices" },
                        copies = { calls += "copies" }, cloudMachine = { calls += "machine $it" },
                    ),
                    enclave = enclave, enclaveActions = enclaveActions,
                )
            }
        }
    }

    private fun set(next: Move, actId: String = "") = compose.runOnIdle { ui = shows(next, actId) }

    // the list composes only what is in view
    private fun says(text: String) = kitSaid(text).let { matcher ->
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(matcher)
        compose.onNode(matcher).assertExists()
    }

    private fun saysNot(text: String) = compose.onNode(kitSaid(text)).assertDoesNotExist()

    private fun button(label: String) = compose.onNode(hasText(label) and hasClickAction())

    private fun tap(label: String) = button(label).performClick()

    /** The same for one that stands in the list, and not at the page's foot. */
    private fun tapInList(label: String) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(label) and hasClickAction())
        // it is brought to the page's lower edge, where "More below" lies over it until the page is read
        button(label).assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
    }

    /** The end of what a yes waits for, where the page is longer than its place. */
    private fun readToEnd() {
        val more = compose.onAllNodes(hasText("More below") and hasClickAction())
        if (more.fetchSemanticsNodes().isNotEmpty()) more[0].performClick()
        compose.waitForIdle()
    }

    private fun called() = compose.runOnIdle { calls.joinToString().also { calls.clear() } }

    @Test
    fun eachSentenceHasItsPlacesFilled() {
        show(StorageMoveSamples.toUs)
        for (text in listOf(
            "Your storage moves to URnetwork first",
            "They’re on this device now",
            "It takes about 12 minutes",
            "10 GB of storage with URnetwork is included in your plan.",
            "paid from your credit: about $0.12 a month.",
            "Mara’s laptop gets full access",
            "Paired on",
            // a device without a name is said to have none
            "Unnamed device gets full access",
            "until you choose “Move and continue”, and you pay nothing before",
        )) says(text)
        // it says what moves in words, and lists nothing
        saysNot("photos")
        set(StorageMoveSamples.ask)
        says("can’t be restored once it has changed over: draft.md and todo.txt.")
        says("Connect these again afterwards: Hermes and Unnamed device")
        set(StorageMoveSamples.waitsForSessions)
        says("Fix the build and 2 more")
        set(StorageMoveSamples.waitsForCredit)
        says("Add $1.21, and the move goes on.")
        set(StorageMoveSamples.moving)
        says("2.0 GB of 6.0 GB")
        says("photos")
        set(StorageMoveSamples.doneUp)
        says("Moved 6.0 GB to URnetwork")
        // where it came to this phone, the sentence says so
        set(StorageMoveSamples.doneUp.copy(to = StorageMoveSamples.home.to))
        says("Moved 6.0 GB to this device")
    }

    // what only its owner can move is said before the yes: whose it is, where it stays, what brings it and until when
    /** Merge isn't among the answers where git's history can't be merged yet, and the reason says so. */
    @Test
    fun aClashOfGitHistorySaysWhyThereIsNoMerge() {
        val clash = MoveClash(1, repoName = "code", kindId = "general", reasonId = "git", choiceIds = listOf(Sdk.SidecarMigrationKeepBoth, Sdk.SidecarMigrationSkip), keepBothName = "code (Pixel)")
        show(StorageMoveSamples.toUs)
        compose.runOnIdle { ui = ui.copy(clash = clash) }
        says("This version can’t merge git repositories yet")
        says("code (Pixel)")
        saysNot("Merge")
    }

    @Test
    fun whoseFoldersStayIsSaidWithTheirNames() {
        val caution = Sdk.SidecarStorageLineToneCaution
        val home = StorageMoveSamples.home
        show(home.copy(lines = listOf(
            StorageLine("storage_stays_people", caution, names = listOf("Mara", "Jonas")),
            StorageLine("storage_stays_devices_unnamed", caution),
            StorageLine("storage_stays_until", caution, atMillis = StorageMoveSamples.AT),
        )))
        for (text in listOf(
            "stays with URnetwork: passwords, mail, sessions and folders of Mara and Jonas.",
            "until you open URnetwork on the device that made them.",
            "URnetwork deletes what’s still there on",
        )) says(text)
        // from a device: that device and the people each stand in their own place
        set(home.copy(lines = listOf(
            StorageLine("storage_stays_lost_device", caution, name = "Studio", names = listOf("Mara")),
            StorageLine("storage_stays_keep_on", name = "Studio"),
        )))
        says("Some folders of Mara stay on Studio.")
        says("Keep Studio on until then.")
        set(home.copy(lines = listOf(StorageLine("storage_part_moving", Sdk.SidecarStorageLineToneTitle, name = "Studio"))))
        says("Your own passwords, mail and sessions are moving to Studio")
    }

    // the sdk's list is the page's order, and one that this app doesn't know is left out
    @Test
    fun theSentencesStandInTheirOrder() {
        val home = StorageMoveSamples.home
        show(home.copy(lines = home.lines.take(3) + StorageLine("a sentence of next year") + StorageLine("storage_move_offer_second", "a tone of next year")))
        val tops = listOf("Move to this device", "come to this device (6.0 GB).", "It takes about 20 minutes", "Another admin has to approve it too.").map {
            compose.onNode(kitSaid(it)).fetchSemanticsNode().positionInRoot.y
        }
        assertEquals(tops.sorted(), tops)
        saysNot("next year")
    }

    // a yes names the plan that was drawn, so that one to an older plan does nothing
    @Test
    fun aPressIsPassedOnWithWhatWasShown() {
        show(StorageMoveSamples.toUs)
        readToEnd()
        tap("Move and continue")
        assertEquals("press 7 'm' start", called())
        tap("Not now")
        assertEquals("back", called())
        set(StorageMoveSamples.removedDevice)
        tap("Remove it")
        assertEquals("press 7 'm' remove_device", called())
        tap("Keep it in the network")
        assertEquals("press 7 'm' keep_device", called())
        set(StorageMoveSamples.waitsForWifi)
        tap("Use mobile data")
        assertEquals("press 7 'm' mobile_data", called())
        set(StorageMoveSamples.toUs.copy(buttons = listOf(StorageMoveSamples.toUs.buttons.first().copy(enabled = false))))
        button("Move and continue").assertIsNotEnabled()
        // while one act runs no other begins
        set(StorageMoveSamples.copying, actId = Sdk.SidecarStorageMoveActPause)
        button("Cancel the move").assertIsNotEnabled()
    }

    @Test
    fun aButtonOfAPageOpensIt() {
        show(StorageMoveSamples.unpaid)
        tap("Continue to payment")
        assertEquals("pay 'team'", called())
        set(StorageMoveSamples.waitsForCredit)
        tap("Compute balance")
        assertEquals("balance", called())
        set(StorageMoveSamples.refused)
        tap("Contact Support")
        assertEquals("support: The move of my storage to URnetwork stopped on This device. Reason: refused", called())
        tap("Retry")
        assertEquals("press 7 'm' refresh", called())
        set(StorageMoveSamples.done)
        tap("Export a copy")
        assertEquals("export", called())
        tap("Done")
        assertEquals("back", called())
        // one that this app doesn't know isn't offered
        set(StorageMoveSamples.done.copy(buttons = listOf(StorageButton("an act of next year", "done"), StorageButton(Sdk.SidecarStorageActionPause, "a word of next year"))))
        button("Done").assertDoesNotExist()
        saysNot("next year")
    }

    // each lessens what a lost device costs
    @Test
    fun aSecondDeviceAndFullCopiesHaveTheirPages() {
        show(StorageMoveSamples.toUs.copy(buttons = listOf(StorageButton(Sdk.SidecarStorageActionOpenDevices, "storage_device_offer_enclave_add_device"))))
        tapInList("Add a second device")
        assertEquals("devices", called())
        set(StorageMoveSamples.moving.copy(buttons = listOf(StorageButton(Sdk.SidecarStorageActionOpenCopies, "storage_copy_title"))))
        tapInList("Full copies")
        assertEquals("copies", called())
    }

    // the sdk's button opens nothing until the enclave says that it can be unlocked, and is there once
    @Test
    fun anEnclaveThatRestartedIsUnlockedFromItsMove() {
        val locked = StorageEnclaveUi(Sdk.SidecarStorageEnclaveLocked, Sdk.SidecarCloudAmazon, machineKey = "a", canUnlock = true)
        show(StorageMoveSamples.waitsForEnclave)
        button("Unlock").assertIsNotEnabled()
        // the enclave is read at once: its last reading can be from before it started again
        assertEquals("read", called())
        compose.runOnIdle { enclave = locked }
        says("The computer in AWS that holds your storage has restarted and is locked.")
        tap("Unlock")
        assertEquals("unlock", called())
        // where this phone has to sign in first, that is the button to press
        compose.runOnIdle { enclave = locked.copy(canUnlock = false, needsSignIn = true) }
        button("Unlock").assertIsNotEnabled()
        tapInList("Sign in to AWS")
        assertEquals("sign in", called())
        tapInList("Cloud machines")
        assertEquals("machine a", called())
        // under another button of the move it has its own
        compose.runOnIdle { enclave = locked }
        set(StorageMoveSamples.waitsForCredit)
        tapInList("Unlock")
        assertEquals("unlock", called())
        // nothing is said of a cloud that isn't known, or in a state of next year
        compose.runOnIdle { enclave = locked.copy(cloudId = "") }
        button("Unlock").assertDoesNotExist()
        compose.runOnIdle { enclave = locked.copy(stateId = "a state of next year") }
        button("Unlock").assertDoesNotExist()
    }

    // nothing is asked of the sdk before the person said yes to what is lost
    @Test
    fun aQuestionComesBeforeItsAct() {
        // under a finger no button has the focus
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        show(StorageMoveSamples.lost)
        tap("Continue without it")
        for (text in listOf(
            "Continue without sam-phone?", "The move stopped halfway", "is gone: mail, sessions and files that no other device of yours has.", "could be missing too",
        )) compose.onNodeWithText(text, substring = true).assertExists()
        button("Keep waiting").assertIsFocused().performClick()
        saysNot("The move stopped halfway")
        assertEquals("", called())
        set(StorageMoveSamples.copying)
        tap("Cancel the move")
        compose.onNodeWithText("What was copied for the move is deleted again.", substring = true).assertExists()
        button("Cancel").assertIsFocused().performClick()
        assertEquals("", called())
        tap("Cancel the move")
        compose.onAllNodes(hasText("Cancel the move") and hasClickAction())[1].performClick()
        assertEquals("press 7 'm' cancel", called())
        // a question that can't be asked whole isn't asked, and what it is for isn't offered
        val question = StorageMoveSamples.cancel
        set(StorageMoveSamples.copying.copy(buttons = listOf(question.copy(confirmLines = question.confirmLines + StorageLine("a loss of next year")))))
        button("Cancel the move").assertDoesNotExist()
    }

    // the yes for a whole storage waits for the phone's lock, two presses ask once, and a prompt that is closed does nothing
    @Test
    fun theDevicesLockIsAskedFirst() {
        val answers = mutableListOf<CompletableDeferred<Boolean>>()
        val asked = mutableListOf<String>()
        val confirmed = ConfirmedMove(actions, CoroutineScope(Dispatchers.Unconfined)) { button, count ->
            asked += "${button.wordId} $count"
            CompletableDeferred<Boolean>().also { answers += it }.await()
        }
        for ((move, prompt) in listOf(
            StorageMoveSamples.toUs to "storage_move_offer_action 0",
            StorageMoveSamples.home to "storage_move_title 0",
            StorageMoveSamples.lost to "storage_move_lost_go_on 0",
            // the prompt says how much the second yes gives up
            StorageMoveSamples.lostLeft to "storage_move_lost_go_on 2",
        )) {
            asked.clear()
            val button = move.buttons.first()
            confirmed.press(move, button)
            confirmed.press(move, button)
            assertEquals(listOf(prompt), asked)
            answers.last().complete(false)
            assertEquals(emptyList<String>(), calls)
            confirmed.press(move, button)
            answers.last().complete(true)
            assertEquals(listOf("press 7 '${move.key}' ${button.actionId}"), calls)
            calls.clear()
        }
        // what a running move asks takes no more than the press
        asked.clear()
        confirmed.press(StorageMoveSamples.copying, StorageMoveSamples.copying.buttons.first())
        assertEquals(listOf("press 7 'm' pause"), calls)
        assertTrue(asked.isEmpty())
    }

    @Test
    fun whereItGoesIsChosenAmongTheDevices() {
        show(StorageMoveSamples.chooseDevice)
        button("Move storage").assertIsNotEnabled()
        says("Choose the device that will hold your storage.")
        tap("Mara’s laptop")
        assertEquals("place l", called())
        // one that is away says since when, and can't be chosen
        says("Last heard from it:")
        button("old phone").assertIsNotEnabled()
        tap("build server")
        assertEquals("place c", called())
        set(StorageMoveSamples.toLaptop)
        says("Your settings, mail, sessions and files move to Mara’s laptop (6.0 GB).")
        readToEnd()
        tap("Move storage")
        assertEquals("press 7 '' start", called())
        // one place is no choice
        set(StorageMoveSamples.toLaptop.copy(places = StorageMoveSamples.places.take(1)))
        saysNot("Where to")
    }

    // a phone that sleeps stops the app, and one whose move waits or is over may sleep
    @Test
    fun theScreenStaysOnOnlyWhileThisAppMoves() {
        show(StorageMoveSamples.toUs)
        assertFalse(compose.runOnIdle { view.keepScreenOn })
        for ((next, on) in listOf(
            StorageMoveSamples.moving to true,
            StorageMoveSamples.waitsForWifi to false,
            StorageMoveSamples.copying to true,
            StorageMoveSamples.copying.copy(keepOpen = false, doneByName = "nas") to false,
            StorageMoveSamples.account to true,
            StorageMoveSamples.stopped to false,
            StorageMoveSamples.done to false,
        )) {
            set(next)
            assertEquals(next.stepId, on, compose.runOnIdle { view.keepScreenOn })
        }
    }

    // the lists of the page stay fields of their own
    @Test
    fun whatEachDeviceHasAndWhatIsLostIsListed() {
        show(StorageMoveSamples.moving.copy(devices = StorageMoveSamples.devices))
        for (text in listOf("Your devices", "Starts once you agree there")) says(text)
        // a folder's row says "Moved" too
        val moved = hasText("sam-phone") and hasText("Moved")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(moved)
        compose.onNode(moved).assertExists()
        // one device alone is what the page is about already
        set(StorageMoveSamples.moving.copy(devices = StorageMoveSamples.devices.take(1)))
        saysNot("Your devices")
        set(StorageMoveSamples.lostTurnOn)
        for (text in listOf("Turn these on first, for a few minutes, or remove those that won’t come back.", "nas", "Unnamed device", "Open URnetwork on it")) says(text)
        tap("Other devices")
        assertEquals("devices", called())
        set(StorageMoveSamples.lostLeft)
        says("photos")
        says("a1f0c3d2-1b2c-4d3e-8f90-112233445566")
        tap("Continue without it")
        compose.onNodeWithText("Continue without these folders too?").assertExists()
    }

    @Test
    fun aFolderThatIsFreedNamesWhere() {
        show(StorageMoveSamples.freeingHere)
        says("Freeing photos on this device")
        set(StorageMoveSamples.freeingThere)
        says("Freeing photos on Mara’s laptop")
    }

    // what an enclave can lose is said before the yes, and the yes names its last day once more
    @Test
    fun intoAnEnclaveOnlyAfterItsCautionsAndItsDay() {
        show(StorageMoveSamples.toEnclave)
        for (text in listOf(
            "Your storage then stays locked until you unlock it.",
            "If you lose your only device, everything on it is lost, and a recovery code doesn’t help.",
            "build server can hold your storage only until",
        )) says(text)
        tapInList("Add a second device")
        tapInList("Export a copy")
        assertEquals("devices, export", called())
        readToEnd()
        tap("Move storage")
        assertEquals("", called())
        compose.onNodeWithText("Your storage has to leave again by", substring = true).assertExists()
        compose.onAllNodes(hasText("Move storage") and hasClickAction()).let { it[it.fetchSemanticsNodes().lastIndex] }.performClick()
        assertEquals("press 7 '' start", called())
    }

    // on a phone the last caution is below the fold: a yes waits for it, and leaving the page never does
    @Test
    fun aYesWaitsForTheEndOfTheCautions() {
        show(StorageMoveSamples.toEnclave)
        button("Move storage").assertIsNotEnabled()
        tap("Not now")
        assertEquals("back", called())
        readToEnd()
        button("Move storage").assertIsEnabled()
        // what was read is a yes to no other plan
        set(StorageMoveSamples.toEnclave.copy(planVersion = 8))
        button("Move storage").assertIsNotEnabled()
        // repositories that are listed under it are no part of it, and hide none of it
        set(StorageMoveSamples.toEnclave.copy(stepId = Sdk.SidecarStorageMoveStepReview, planVersion = 9))
        button("Move storage").assertIsNotEnabled()
        readToEnd()
        button("Move storage").assertIsEnabled()
        // where no place is chosen yet there is nothing to agree to
        set(StorageMoveSamples.chooseEnclave)
        compose.onNodeWithText("More below").assertDoesNotExist()
    }

    // URnetwork is a place like any other while an enclave has the storage
    @Test
    fun ourServersAreAPlace() {
        show(StorageMoveSamples.chooseEnclave)
        tapInList("URnetwork")
        assertEquals("place ${Sdk.SidecarStorageMoveToHosted}", called())
        set(StorageMoveSamples.outToServers)
        says("From here they go on to URnetwork by themselves")
    }

    // the move's page unlocks by the enclave's own controller, once that one says that it can
    @Test
    fun theEnclaveIsUnlockedFromTheMovesPage() {
        show(StorageMoveSamples.waitsForEnclave)
        button("Unlock").assertIsNotEnabled()
        compose.runOnIdle { enclave = StorageEnclaveUi(Sdk.SidecarStorageEnclaveReady, Sdk.SidecarCloudAmazon, "k", canUnlock = true, errorId = Sdk.SidecarStorageEnclaveErrorOther) }
        says("has proved what runs on it.")
        says("so it stays locked. Nothing was opened or deleted.")
        assertEquals("read", called())
        // one button, and not the sdk's press
        tap("Unlock")
        assertEquals("unlock", called())
        tapInList("Full copies")
        assertEquals("copies", called())
        compose.runOnIdle { enclave = enclave?.copy(canUnlock = false, needsSignIn = true, errorId = Sdk.SidecarCloudErrorSignIn) }
        button("Unlock").assertIsNotEnabled()
        tapInList("Sign in to AWS")
        assertEquals("sign in", called())
    }

    // each text takes exactly the values that its line has for it
    @Test
    fun everySentenceTakesItsValues() {
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        for ((word, line) in storageLineWords) {
            val text = if (line.plural) resources.getQuantityText(line.id, 2).toString() else resources.getText(line.id).toString()
            val places = Regex("%(\\d+)\\$[sd]").findAll(text).map { it.groupValues[1].toInt() }.toSet()
            assertEquals(word, (1..line.places.size).toSet(), places.ifEmpty { if (text.contains(Regex("%[sd]"))) setOf(1) else emptySet() })
        }
    }

    @Test
    fun aPlansEndSaysWhatBecomesOfTheFiles() {
        var end by mutableStateOf(StorageMoveSamples.keptFor(60))
        compose.setContent {
            URNetworkTheme { StoragePlanEndCard(end, StorageMoveLinks(plan = { calls += "plan" }, home = { calls += "home" }, takeout = { calls += "takeout" })) }
        }
        for (text in listOf("Your plan has ended", "URnetwork keeps what you stored until", "60 days left", "You can still read everything.")) {
            compose.onNode(kitSaid(text)).assertExists()
        }
        for ((label, page) in listOf("Move to this device" to "home", "Take everything out" to "takeout", "Choose a plan" to "plan")) {
            tap(label)
            assertEquals(page, called())
        }
        compose.runOnIdle { end = StorageMoveSamples.keptFor(1) }
        compose.onNode(kitSaid("1 day left")).assertExists()
        compose.runOnIdle { end = StorageMoveSamples.deleted }
        compose.onNode(kitSaid("What was stored with URnetwork has been deleted.")).assertExists()
        compose.onNode(hasClickAction()).assertDoesNotExist()
    }
}
