package com.bringyour.network.ui.account.storage

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The sdk's calls that a start is made of. */
internal interface TakeoutCalls {
    fun setLogins(include: Boolean)
    fun choosePlace(folder: String, name: String)
    fun cannotUnlock()

    // word is what the person typed where the sdk asks for one
    fun begin(word: String)
    fun goOn(folder: String, name: String, word: String)
}

/**
 * From the person's press to the copy: the folder, the phone's own unlock,
 * and then the sdk's call. The picker and the prompt are in front of the app,
 * which closes its Sidecar meanwhile, so what the person chose is told to a
 * new controller once more. Nothing of it is kept beyond the press: an app
 * that was ended in between, or a page that was left, begins nothing. Main
 * thread.
 */
internal class TakeoutStart(
    private val scope: CoroutineScope,
    // the page, null while the app has no controller of it
    private val ui: Flow<TakeoutUi?>,
    private val calls: () -> TakeoutCalls?,
    // keeps the folder for the copy, and lets the app write there
    private val keep: (folder: Uri) -> Unit,
    // the folder's name, as the phone shows it
    private val nameOf: suspend (folder: Uri) -> String,
    // whether the phone has a screen lock to ask for
    private val canUnlock: () -> Boolean,
) {
    private class Pressed(val goesOn: Boolean, val logins: Boolean, val word: String)

    private var pressed: Pressed? = null
    private var asked: CompletableDeferred<Boolean>? = null
    private var prompts = 0L

    /** From the folder until the copy runs, for the button. */
    var busy by mutableStateOf(false)
        private set

    /** The number of the prompt that waits for the person, 0 for none. */
    var unlock by mutableStateOf(0L)
        private set

    /** The phone wasn't unlocked, so nothing was copied. */
    var refused by mutableStateOf(false)
        private set

    /** The button was pressed, with what the page showed of the logins, and the word that was typed. The picker comes next. */
    fun pick(goesOn: Boolean, logins: Boolean, word: String = "") {
        if (busy) return
        refused = false
        pressed = Pressed(goesOn, logins && !goesOn, word)
    }

    /** What the picker gave, null where the person left it. */
    fun picked(folder: Uri?) {
        val now = pressed ?: return
        pressed = null
        if (folder != null) run(now, folder)
    }

    /** Without a picker, in the folder that the copy is in. */
    fun goOn(word: String = "") {
        if (busy) return
        refused = false
        run(Pressed(goesOn = true, logins = false, word), folder = null)
    }

    fun unlocked(number: Long, unlocked: Boolean) {
        if (number == unlock) asked?.complete(unlocked)
    }

    private fun run(now: Pressed, folder: Uri?) {
        busy = true
        scope.launch {
            try {
                if (folder != null) keep(folder)
                val place = folder?.toString().orEmpty()
                val name = folder?.let { nameOf(it) }.orEmpty()
                var page = ready(now, place, name) ?: return@launch
                if (page.asksDeviceUnlock) {
                    if (!prompt()) {
                        refused = true
                        return@launch
                    }
                    // the prompt may have closed the controller it was asked for
                    page = ready(now, place, name) ?: return@launch
                }
                // the page asks for the word then
                if (page.asksWord.isNotEmpty() && now.word.isBlank()) return@launch
                val started = calls() ?: return@launch
                val word = if (page.asksWord.isEmpty()) "" else now.word.trim()
                if (now.goesOn) started.goOn(place, name, word) else started.begin(word)
                withTimeoutOrNull(STARTS_MILLIS) { ui.first { it != null && (it.stateId in goingOn || it.errorId.isNotEmpty()) } }
            } finally {
                busy = false
            }
        }
    }

    private suspend fun prompt(): Boolean {
        val answer = CompletableDeferred<Boolean>()
        asked = answer
        prompts += 1
        unlock = prompts
        return try {
            answer.await()
        } finally {
            asked = null
            unlock = 0
        }
    }

    /** The page once it can start as the person asked, null where it can't: the page then says why. */
    private suspend fun ready(now: Pressed, place: String, name: String): TakeoutUi? {
        var told = false
        var toldNoLock = false
        var counting = false
        val isReady: (TakeoutUi?) -> Boolean = { shown ->
            counting = shown?.stateId == Sdk.SidecarTakeoutStateCounting
            when {
                // each new controller is told once
                shown == null -> {
                    told = false
                    toldNoLock = false
                    false
                }
                shown.stateId.isEmpty() -> false
                // without a lock the sdk asks for a word instead, and leaves the logins out
                shown.asksDeviceUnlock && !canUnlock() -> {
                    if (!toldNoLock) {
                        toldNoLock = true
                        calls()?.cannotUnlock()
                    }
                    false
                }
                now.goesOn -> shown.canGoOn || shown.stateId != Sdk.SidecarTakeoutStateStopped || shown.errorId.isNotEmpty()
                // what it has already is not told again: nothing would change then, and nothing be told back
                !told && !(shown.place == place && shown.logins == now.logins && shown.errorId.isEmpty()) -> {
                    told = true
                    if (shown.place != place || shown.errorId.isNotEmpty()) calls()?.choosePlace(place, name)
                    if (shown.logins != now.logins) calls()?.setLogins(now.logins)
                    false
                }
                shown.place != place || shown.readingPlace -> false
                else -> can(shown, now) || shown.errorId.isNotEmpty() || 0 <= shown.freeByteCount && !shown.hasRoom || now.logins && !shown.canLogins
            }
        }
        while (true) {
            val shown = withTimeoutOrNull(READY_MILLIS) { ui.first { isReady(it) } }
            if (shown != null) return shown.takeIf { can(it, now) }
            // to count much of a network's storage takes its time, and the page says that it does
            if (!counting) return null
        }
    }

    // never without the logins that were asked for, and never with ones that weren't
    private fun can(shown: TakeoutUi, now: Pressed): Boolean = if (now.goesOn) shown.canGoOn else shown.canBegin && shown.logins == now.logins

    private companion object {
        const val STARTS_MILLIS = 15_000L

        // a folder that takes longer to look at is asked for again with the next press
        const val READY_MILLIS = 60_000L
        val goingOn = setOf(Sdk.SidecarTakeoutStateRunning, Sdk.SidecarTakeoutStateWaiting, Sdk.SidecarTakeoutStateDone)
    }
}
