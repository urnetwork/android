package com.bringyour.network.ui.account.storage

import android.app.Application
import android.net.Uri
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** From the press to the copy: the folder, the phone's own unlock, and only then the sdk's call. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class TakeoutStartTest {
    private val folder: Uri = Uri.parse("content://com.example.documents/tree/usb")
    private val ready = TakeoutUi(
        PageRead(KitShown(KitBody.Content)), stateId = Sdk.SidecarTakeoutStateReady, asksDeviceUnlock = true, canLogins = true,
    )
    private val stopped = ready.copy(stateId = Sdk.SidecarTakeoutStateStopped, place = folder.toString(), canGoOn = true)
    private val ui = MutableStateFlow<TakeoutUi?>(ready)
    private val asked = mutableListOf<String>()
    private val kept = mutableListOf<Uri>()
    private val job = Job()
    private var hasRoom = true

    private val calls = object : TakeoutCalls {
        override fun setLogins(include: Boolean) {
            asked += "logins $include"
            ui.update { it?.copy(logins = include && it.canLogins) }
        }

        override fun choosePlace(folder: String, name: String) {
            asked += "place"
            assertEquals("USB stick", name)
            ui.update { it?.copy(place = folder, freeByteCount = 10, hasRoom = hasRoom, canBegin = hasRoom && it.stateId == Sdk.SidecarTakeoutStateReady, errorId = "") }
        }

        override fun cannotUnlock() {
            asked += "no lock"
            ui.update { it?.copy(asksDeviceUnlock = false, asksWord = "takeout", canLogins = false, logins = false) }
        }

        override fun begin(word: String) {
            asked += "begin $word".trim()
            ui.update { it?.copy(stateId = Sdk.SidecarTakeoutStateRunning) }
        }

        override fun goOn(folder: String, name: String, word: String) {
            asked += "go on $folder $word".trim()
            ui.update { it?.copy(stateId = Sdk.SidecarTakeoutStateRunning) }
        }
    }
    private var locks = true
    private val start = TakeoutStart(CoroutineScope(Dispatchers.Unconfined + job), ui, { calls }, { kept += it }, { "USB stick" }, { locks })

    @After
    fun end() = job.cancel()

    @Test
    fun theFolderThenTheUnlockThenTheCopy() {
        start.pick(goesOn = false, logins = true)
        assertEquals(emptyList<String>(), asked)
        start.picked(folder)
        assertEquals(listOf(folder), kept)
        // nothing begins before the phone was unlocked
        assertEquals(listOf("place", "logins true"), asked)
        assertTrue(start.busy)
        val number = start.unlock
        assertTrue(0 < number)
        // an answer to an earlier prompt is none to this one
        start.unlocked(number - 1, true)
        assertFalse("begin" in asked)
        start.unlocked(number, true)
        assertEquals(listOf("place", "logins true", "begin"), asked)
        assertFalse(start.busy)
        assertEquals(0L, start.unlock)
    }

    @Test
    fun withoutTheUnlockNothingIsCopied() {
        start.pick(goesOn = false, logins = false)
        start.picked(folder)
        start.unlocked(start.unlock, false)
        assertEquals(listOf("place"), asked)
        assertTrue(start.refused)
        assertFalse(start.busy)
        // the next press starts over, and says nothing of the last one
        start.pick(goesOn = false, logins = false)
        assertFalse(start.refused)
    }

    @Test
    fun aPickerThatWasLeftStartsNothing() {
        start.pick(goesOn = false, logins = true)
        start.picked(null)
        start.picked(folder)
        assertEquals(emptyList<String>(), asked)
        assertEquals(emptyList<Uri>(), kept)
        assertFalse(start.busy)
    }

    /** The app closes its Sidecar behind the prompt: the new controller knows neither the folder nor the logins. */
    @Test
    fun aNewControllerIsToldAgain() {
        start.pick(goesOn = false, logins = true)
        start.picked(folder)
        ui.value = null
        start.unlocked(start.unlock, true)
        assertFalse("begin" in asked)
        assertTrue(start.busy)
        ui.value = ready
        assertEquals(listOf("place", "logins true", "place", "logins true", "begin"), asked)
        assertFalse(start.busy)
    }

    @Test
    fun aFolderWithoutRoomAsksForNoUnlock() {
        hasRoom = false
        start.pick(goesOn = false, logins = false)
        start.picked(folder)
        assertEquals(listOf("place"), asked)
        assertEquals(0L, start.unlock)
        assertFalse(start.busy)
    }

    @Test
    fun aStoppedCopyGoesOnWhereItIsOrInTheFolderThatIsShownAgain() {
        ui.value = stopped
        start.goOn()
        start.unlocked(start.unlock, true)
        assertEquals(listOf("go on"), asked)
        assertEquals(emptyList<Uri>(), kept)
        asked.clear()
        ui.value = stopped
        // what goes on has the logins that it began with, whatever a page showed
        start.pick(goesOn = true, logins = true)
        start.picked(folder)
        start.unlocked(start.unlock, true)
        assertEquals(listOf("go on $folder"), asked)
        assertEquals(listOf(folder), kept)
    }

    /** A phone without a lock asks for the word in its place, and never copies the logins. */
    @Test
    fun withoutALockItTakesTheWordAndNoLogins() {
        locks = false
        start.pick(goesOn = false, logins = false, word = "")
        start.picked(folder)
        // the page has a field for it now
        assertEquals(listOf("no lock", "place"), asked)
        assertEquals("takeout", ui.value?.asksWord)
        assertFalse(start.busy)
        asked.clear()
        start.pick(goesOn = false, logins = false, word = " takeout ")
        start.picked(folder)
        assertEquals(listOf("begin takeout"), asked)
        assertEquals(0L, start.unlock)
        // the logins that were asked for before the lock was taken off go nowhere
        asked.clear()
        ui.value = ready
        start.pick(goesOn = false, logins = true, word = "takeout")
        start.picked(folder)
        assertFalse(asked.any { "begin" in it })
        assertFalse(start.busy)
    }

    /** What there is may take long to count, longer than a folder is waited for. */
    @Test
    fun itWaitsWhileItIsCounted() {
        ui.value = ready.copy(stateId = Sdk.SidecarTakeoutStateCounting)
        start.pick(goesOn = false, logins = false)
        start.picked(folder)
        assertTrue(start.busy)
        assertEquals(0L, start.unlock)
        ui.update { it?.copy(stateId = Sdk.SidecarTakeoutStateReady, canBegin = true) }
        start.unlocked(start.unlock, true)
        assertEquals(listOf("place", "begin"), asked)
    }

    @Test
    fun whereTheSdkAsksForNoUnlockThereIsNoPrompt() {
        ui.value = ready.copy(asksDeviceUnlock = false)
        start.pick(goesOn = false, logins = false)
        start.picked(folder)
        assertEquals(listOf("place", "begin"), asked)
        assertEquals(0L, start.unlock)
    }
}
