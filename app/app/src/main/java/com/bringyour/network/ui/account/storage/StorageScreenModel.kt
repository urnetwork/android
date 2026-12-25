package com.bringyour.network.ui.account.storage

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The storage as the screen last read it. */
internal sealed interface StorageView {
    data object Loading : StorageView

    // the sdk offers no Storage() yet: the screen is its coming state
    data object Coming : StorageView

    // the sdk's answer did not decode: drawn as unread, with Retry
    data object Unreadable : StorageView

    data class Ready(val state: StorageState) : StorageView
}

/** What the person may change here (ST3, ST4), pair (ST18) and join (ST7). */
internal enum class StorageAct { BACKUP, CAP, CACHE_CAP, FORMAT, PAIR, JOIN }

/** Where one act stands: the screen holds at most one at a time. */
internal sealed interface StorageStep {
    val act: StorageAct

    // the act is on its way
    data class Sending(override val act: StorageAct) : StorageStep

    // the act did not take: the refusal's words, shown as the sdk wrote them
    data class Refused(override val act: StorageAct, val code: String, val message: String) : StorageStep
}

/** Account › Storage as the person sees it. */
internal data class StorageUi(
    val view: StorageView = StorageView.Loading,
    val step: StorageStep? = null,
    // this island's join of the network's store, null while there is none to say anything of
    val join: StorageJoin? = null,
)

/**
 * Account › Storage's state machine (DESIGN-UI ST3, ST4; ST1's and ST2's lines
 * read the same state), main-thread confined. It reads Storage().State() each
 * time the screen shows and each time the listener says it changed, and asks
 * for a fresh read as the screen appears. An act sends the person's choice and
 * shows the sdk's refusal in its own words; the state that follows an act
 * arrives through the listener, never as a guess of what it changed. [post]
 * brings each answer to the main thread; an answer for an earlier target, or
 * for an act the person left, is dropped.
 */
internal class StorageScreenModel(
    private val post: (() -> Unit) -> Unit,
) {
    var ui by mutableStateOf(StorageUi())
        private set

    private var controller: StorageController? = null
    @Volatile private var visible = false
    private var generation = 0L
    // the screen appeared and has not looked for the network's store since
    private var joinDue = false
    @Volatile private var actGeneration = 0L

    /** Told by Storage(): the state is read again while the screen shows, else at its next appearance. */
    val listener = object : StorageListener {
        override fun onStorageChanged() = post {
            if (visible) read()
        }
    }

    fun setTarget(next: StorageController?) {
        if (next === controller) return
        controller?.setListener(null)
        generation += 1
        actGeneration += 1
        controller = next
        ui = StorageUi()
        next?.setListener(listener)
        if (visible) appear()
    }

    fun setVisible(next: Boolean) {
        if (visible == next) return
        visible = next
        if (next) {
            appear()
        } else {
            generation += 1
            if (ui.step?.act == StorageAct.PAIR) {
                actGeneration += 1
                ui = ui.copy(step = null)
            }
            // Drop comparison numbers as the screen leaves the foreground.
            ui = ui.copy(join = null)
            val state = (ui.view as? StorageView.Ready)?.state
            if (state?.pairingOpen == true || state?.pairings?.isNotEmpty() == true) {
                ui = ui.copy(view = StorageView.Loading)
            }
        }
    }

    fun retry() {
        if (ui.view == StorageView.Unreadable) appear()
    }

    /** "Include in this phone's backup" (Q-UI-72): only where the state offers it. */
    fun setBackup(enabled: Boolean) {
        val status = (ui.view as? StorageView.Ready)?.state?.status
        if (!storageOffersBackup(status) || status?.backup == enabled) return
        send(StorageAct.BACKUP) { target, answer -> target.setBackup(enabled, answer) }
    }

    /** This device's cap on the store it holds: 0 none (ST4). */
    fun setCap(byteCount: Long) {
        if (byteCount < 0) return
        val part = storageDevicePart((ui.view as? StorageView.Ready)?.state?.status)
        if (part !is StorageDevicePart.Holder) return
        send(StorageAct.CAP) { target, answer -> target.setCap(byteCount, answer) }
    }

    /** This device's cache cap: 0 none, [STORAGE_CACHE_CAP_DEFAULT] the phone's default (ST4). */
    fun setCacheCap(byteCount: Long) {
        if (byteCount < 0 && byteCount != STORAGE_CACHE_CAP_DEFAULT) return
        val part = storageDevicePart((ui.view as? StorageView.Ready)?.state?.status)
        if (part !is StorageDevicePart.Cache) return
        send(StorageAct.CACHE_CAP) { target, answer -> target.setCacheCap(byteCount, answer) }
    }

    /**
     * The format of the store this device holds (ST4), changed from [shown],
     * the one the person read and was asked about: a change made elsewhere
     * since then would be undone by a choice that says the whole format, so
     * nothing is sent. No deletion stands without the format.
     */
    fun setFormat(shown: StorageFormat, next: StorageFormat) {
        val part = storageDevicePart((ui.view as? StorageView.Ready)?.state?.status)
        if (part !is StorageDevicePart.Holder || part.format != shown || next == shown) return
        if (!next.on && (next.purge || next.drop)) return
        send(StorageAct.FORMAT) { target, answer -> target.setFormat(next, answer) }
    }

    /** Only an explicit UI action can reach the pairing methods. */
    fun pair(action: StoragePairAction, now: Long = System.currentTimeMillis()) {
        val state = (ui.view as? StorageView.Ready)?.state ?: return
        if (!visible || ui.step != null || !state.permits(action, now)) return
        send(StorageAct.PAIR) { target, answer ->
            val sent = actGeneration
            target.pair(action, { visible && sent == actGeneration }, answer)
        }
    }

    /** The join as it stands now, which no listener tells: the screen asks again while it shows one. */
    fun readJoin(refresh: Boolean = false) {
        val target = controller ?: return
        if (!visible || !island()) return
        val readGeneration = generation
        target.join(refresh) { answer ->
            post {
                if (readGeneration != generation) return@post
                val joined = answer?.joined == true && ui.join?.joined != true
                // a read that failed leaves what the person compares on the screen
                if (answer != null) ui = ui.copy(join = answer)
                if (joined && visible) appear()
            }
        }
    }

    /** The person's word on the store [shown], only while the screen still shows that number for it. */
    fun judgeJoin(shown: StorageJoinCandidate, matches: Boolean) {
        val join = ui.join ?: return
        if (!visible || ui.step != null || !island() || !shown.comparable || join.candidates.singleOrNull { it.holderId == shown.holderId } != shown) return
        send(StorageAct.JOIN) { target, answer -> target.judgeJoin(shown, matches, answer) }
    }

    private fun island(): Boolean = (ui.view as? StorageView.Ready)?.state?.status?.mode == StorageMode.ISLAND

    fun refreshPairings() {
        if (visible) controller?.refresh()
    }

    fun dismissRefusal() {
        if (ui.step is StorageStep.Refused) ui = ui.copy(step = null)
    }

    fun close() {
        controller?.setListener(null)
        controller = null
        generation += 1
        actGeneration += 1
    }

    // a fresh read in the background, and the state as last read at once
    private fun appear() {
        joinDue = true
        controller?.refresh()
        read()
    }

    private fun read() {
        val target = controller ?: return
        val readGeneration = generation
        target.read { answer ->
            post {
                if (readGeneration != generation) return@post
                ui = ui.copy(
                    view = when (answer) {
                        StorageRead.Coming -> StorageView.Coming
                        StorageRead.Unreadable -> StorageView.Unreadable
                        is StorageRead.Ready -> StorageView.Ready(answer.state)
                    },
                )
                // the network's store in use has none left to join
                if (!island()) {
                    ui = ui.copy(join = null)
                } else if (joinDue) {
                    joinDue = false
                    readJoin(refresh = true)
                }
            }
        }
    }

    private fun send(act: StorageAct, call: (StorageController, (StorageAnswer) -> Unit) -> Unit) {
        val target = controller ?: return
        if (ui.step is StorageStep.Sending) return
        actGeneration += 1
        val sent = actGeneration
        ui = ui.copy(step = StorageStep.Sending(act))
        call(target) { answer ->
            post {
                if (sent != actGeneration) return@post
                ui = ui.copy(
                    step = when (answer) {
                        StorageAnswer.Done -> null
                        is StorageAnswer.Refused -> StorageStep.Refused(act, answer.code, answer.message)
                    },
                )
                if (answer == StorageAnswer.Done && visible) read()
                // a refusal too may have declined the store
                if (act == StorageAct.JOIN) readJoin()
            }
        }
    }
}
