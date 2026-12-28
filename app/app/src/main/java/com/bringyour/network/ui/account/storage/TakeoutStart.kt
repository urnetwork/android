package com.bringyour.network.ui.account.storage

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The sdk's calls that a start is made of. [word] is what the person typed where the sdk asks for one. */
internal interface TakeoutCalls {
    fun cannotUnlock()

    /** The copy begins by itself once the folder is looked at and what there is is counted, and not where something stands in the way. */
    fun choosePlaceAndBegin(folder: String, name: String, logins: Boolean, word: String)
    fun goOn(folder: String, name: String, word: String)
}

/**
 * From the person's press to the sdk's call: the folder, and the phone's own
 * unlock. The picker and the prompt are in front of the app, which closes its
 * Sidecar meanwhile, so each step waits for a controller that has read. When
 * the copy begins, and whether it can, is the sdk's. Nothing is kept beyond
 * the press: an app that was ended in between, or a page that was left, begins
 * nothing. Main thread.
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

    /** From the folder until the sdk was told, for the button. */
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
                if (shown().asksDeviceUnlock) {
                    // without a lock the sdk asks for a word instead, and leaves the logins out
                    if (!canUnlock()) {
                        calls()?.cannotUnlock()
                        ui.first { it != null && it.stateId.isNotEmpty() && !it.asksDeviceUnlock }
                    } else if (!prompt()) {
                        refused = true
                        return@launch
                    }
                }
                // the prompt may have closed the controller it was asked for
                shown()
                val told = calls() ?: return@launch
                if (now.goesOn) {
                    told.goOn(place, name, now.word.trim())
                } else {
                    told.choosePlaceAndBegin(place, name, now.logins, now.word.trim())
                    // the folder is let go of where the page doesn't have it
                    ui.first { it == null || it.place == place || it.actId.isNotEmpty() || it.stateId !in BEGINS }
                }
            } finally {
                busy = false
            }
        }
    }

    /** The page of a controller that has read. */
    private suspend fun shown(): TakeoutUi = ui.filterNotNull().first { it.stateId.isNotEmpty() }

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
}

// where a copy can begin, now or once it is counted
internal val BEGINS = setOf(Sdk.SidecarTakeoutStateIdle, Sdk.SidecarTakeoutStateCounting, Sdk.SidecarTakeoutStateReady)
