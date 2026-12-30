package com.bringyour.network.ui.account.storage

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.ui.kit.kitSaid
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** The line of a storage in an enclave draws what the sdk says, and passes each press on. When it says what is its sdk controller's test's to cover. */
@Config(qualifiers = WindowSizes.COMPACT)
class StorageEnclaveTest : ScreenshotTest() {

    private val calls = mutableListOf<String>()
    private var ui by mutableStateOf(StorageEnclaveUi())

    private val actions = object : StorageEnclaveActions {
        override fun unlock() { calls += "unlock" }
        override fun signIn() { calls += "sign in" }
        override fun cancelSignIn() { calls += "cancel" }
    }

    private fun show(first: StorageEnclaveUi) {
        ui = first
        compose.setContent {
            URNetworkTheme { StorageEnclaveLine(ui, actions, onMove = { calls += "move" }, onMachine = { calls += "machine $it" }) }
        }
    }

    private fun set(next: StorageEnclaveUi) = compose.runOnIdle { ui = next }

    private fun says(text: String) = compose.onNode(kitSaid(text)).assertExists()

    private fun saysNot(text: String) = compose.onNode(kitSaid(text)).assertDoesNotExist()

    private fun button(label: String) = compose.onNode(hasText(label) and hasClickAction())

    private fun tap(label: String) = button(label).performClick()

    private fun called() = compose.runOnIdle { calls.joinToString().also { calls.clear() } }

    private val locked = StorageEnclaveUi(
        Sdk.SidecarStorageEnclaveLocked, Sdk.SidecarCloudAmazon, "k", canUnlock = true, endsAtMillis = StorageMoveSamples.AT,
    )

    @Test
    fun nothingIsSaidOfOneThatServes() {
        show(StorageEnclaveUi())
        compose.onNode(hasClickAction()).assertDoesNotExist()
    }

    @Test
    fun itIsUnlockedFromItsLine() {
        show(locked)
        says("The computer in AWS that holds your storage has restarted and is locked.")
        tap("Unlock")
        tap("Cloud machines")
        assertEquals("unlock, machine k", called())
        set(locked.copy(stateId = Sdk.SidecarStorageEnclaveOpening, canUnlock = false))
        says("is starting and proving what runs on it.")
        button("Unlock").assertDoesNotExist()
        // another person's device, which doesn't know the computer
        set(StorageEnclaveUi(Sdk.SidecarStorageEnclaveLockedElsewhere))
        says("A device of the network's owner can open it.")
        compose.onNode(hasClickAction()).assertDoesNotExist()
        set(locked.copy(stateId = Sdk.SidecarStorageEnclaveEnding))
        tap("Update")
        assertEquals("unlock", called())
        // Unlock keeps its place while it is under way, and has none before it can be pressed
        set(locked.copy(canUnlock = false, isUnlocking = true))
        button("Unlock").assertExists()
        set(locked.copy(canUnlock = false))
        button("Unlock").assertDoesNotExist()
    }

    /** A sentence without its cloud or its day would say something else, and a state of next year has none. */
    @Test
    fun nothingIsSaidWhereTheSentenceMissesSomething() {
        show(locked)
        for (missing in listOf(
            locked.copy(stateId = "a state of next year"),
            locked.copy(cloudId = ""),
            locked.copy(stateId = Sdk.SidecarStorageEnclaveMoveOut, cloudId = ""),
            locked.copy(stateId = Sdk.SidecarStorageEnclaveMoveOut, endsAtMillis = 0),
            locked.copy(stateId = Sdk.SidecarStorageEnclaveEnding, endsAtMillis = 0),
            locked.copy(stateId = Sdk.SidecarStorageEnclaveEnded, endsAtMillis = 0),
        )) {
            set(missing)
            compose.onNode(hasClickAction()).assertDoesNotExist()
        }
        // the day alone is missing: the state is said, without a line about no day
        set(locked.copy(alsoMoveOut = true, endsAtMillis = 0))
        says("has restarted and is locked.")
        button("Move storage").assertDoesNotExist()
    }

    /** Whoever misses the day loses the storage, so it stands under every state, and nothing closes it. */
    @Test
    fun itsLastDayStandsUnderEveryState() {
        show(locked.copy(alsoMoveOut = true))
        says("is locked. Your storage opens again once you unlock it")
        says("After that it can't be opened again, and everything on it is lost for good.")
        tap("Move storage")
        assertEquals("move", called())
        button("Dismiss").assertDoesNotExist()
        set(locked.copy(stateId = Sdk.SidecarStorageEnclaveMoveOut, canUnlock = false))
        says("Move your storage off the computer in AWS by")
        tap("Move storage")
        assertEquals("move", called())
        set(locked.copy(stateId = Sdk.SidecarStorageEnclaveEnded, canUnlock = false))
        says("can't open your storage any more.")
        button("Move storage").assertDoesNotExist()
    }

    @Test
    fun theCloudsSignInComesFirst() {
        show(locked.copy(canUnlock = false, needsSignIn = true, errorId = Sdk.SidecarCloudErrorSignIn))
        button("Unlock").assertDoesNotExist()
        tap("Sign in to AWS")
        set(ui.copy(signInPageId = Sdk.SidecarSignInPageOpened))
        says("Finish signing in in your browser.")
        button("Sign in to AWS").assertDoesNotExist()
        tap("Cancel")
        assertEquals("sign in, cancel", called())
    }

    @Test
    fun eachErrorOfTheStorageHasItsOwnWords() {
        show(locked)
        for ((id, words) in listOf(
            Sdk.SidecarStorageEnclaveErrorOlder to "This disk holds an older state of your storage",
            Sdk.SidecarStorageEnclaveErrorOther to "This isn't the computer or the disk that held your storage",
            Sdk.SidecarStorageEnclaveErrorSigner to "Only a device of the network's owner can open the storage.",
            Sdk.SidecarStorageEnclaveErrorMoved to "The storage is on another computer now.",
            Sdk.SidecarStorageEnclaveErrorDone to "Unlock it once more.",
            Sdk.SidecarStorageEnclaveErrorLate to "Unlock it once more.",
            Sdk.SidecarCloudErrorEvidence to "Your storage is still on its disk, and locked.",
        )) {
            set(locked.copy(errorId = id))
            says(words)
        }
        set(locked)
        saysNot("Unlock it once more.")
    }
}
