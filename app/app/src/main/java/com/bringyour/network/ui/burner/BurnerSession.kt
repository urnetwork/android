package com.bringyour.network.ui.burner

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceForgets
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A local one-use approval can be withdrawn until the core claims the action. */
internal fun interface BurnerPendingApproval {
    fun withdraw(): Boolean
}

/**
 * What a Burner screen's hold on the sdk's mail is held to (QD-702). Its
 * defaults are [default]'s alone.
 */
data class BurnerSessionSettings(
    // the sdk's mail attaches a moment after the Sidecar opens or enrolls,
    // and the sdk says when (AN-51): a screen reads again at once then, and
    // says mail is not ready where it has not attached within 10 seconds
    val mailWaitMillis: Long,
) {
    companion object {
        fun default() = BurnerSessionSettings(mailWaitMillis = 10_000)
    }
}

/** What a Burner screen's controller is to its [BurnerSession]. */
internal interface BurnerSource {
    // this sidecar's id: whose mail it is. Another id is another sign-in's,
    // and nothing of one may show in the other
    val owner: String

    // calls changed on any thread each time the sdk attaches a component to
    // this sidecar (AN-51), until close, listening from before it returns.
    // A source that cannot tell never calls it, and its screen waits out
    // the settings' wait instead
    fun watchComponents(changed: () -> Unit) {}

    // ends its listeners; a call already made still answers
    fun close()
}

/** Runs a block on the main thread, or drops it where the controller it came from has closed. */
internal typealias BurnerTurn = (block: () -> Unit) -> Unit

/** The screen a [BurnerSession] is for. */
internal interface BurnerSessionScreen {
    // it shows on an open controller: everything is to be read
    fun refresh()

    // it hid, or its controller closed: what runs on time stops, and what may
    // be held only while it shows goes
    fun pause()

    // the person left the device, or another came: nothing of them stays
    fun forget()

    // something it draws changed
    fun render()

    // a read answered, and its answer was taken
    fun answered() = render()
}

/**
 * One Burner screen's hold on the open Sidecar's mail. Main-thread confined.
 *
 * A controller is open while the sidecar runs and belongs to one person's
 * sidecar: another one's id, a sign-out or a removal drops what the screen
 * holds of the first. A background keeps it.
 *
 * It reads only while the screen shows, everything at each appearance. A
 * Sidecar with no mail yet is read again as soon as the sdk says it attached
 * a component (AN-51), and the screen shows mail as coming until the
 * settings' wait runs out; nothing is read on time meanwhile. A read still
 * out when the sdk says so may have asked before the attachment, so it reads
 * once more when it answers, and a read that found no mail before another
 * found it is read again then. An answer that comes after its controller
 * closed is dropped.
 */
internal class BurnerSession<S : Any, C : BurnerSource>(
    private val openController: (sidecar: S, turn: BurnerTurn) -> C,
    private val post: (() -> Unit) -> Unit,
    private val schedule: BurnerSchedule,
    private val settings: BurnerSessionSettings,
    private val screen: BurnerSessionScreen,
) {
    var host: SidecarHostState = SidecarHostState.Off
        private set

    var controller: C? = null
        private set

    var visible = false
        private set

    // the screen is gone: nothing opens again
    var closed = false
        private set

    // whose mail is held: the sidecar's id
    var owner = ""
        private set

    private var sidecar: S? = null
    private var openSidecar: S? = null

    // counts up at each open and close: an answer of an earlier one is dropped
    private var generation = 0L
    // A background keeps the same owner. Sign-out ends the request even on a later sign-in by that person.
    private var ownerEpoch = 0L

    // a read found no mail since everything was last read: the sdk's next
    // attachment, or mail that another read finds, reads everything again
    private var mailMissing = false

    // the wait for the sdk's mail ran out: the screen says it is not ready
    // until mail is found or the person tries again
    private var mailWaitOver = false
    private var mailTimer: BurnerTimer? = null
    private val allReads = mutableListOf<Reads<*>>()

    /** Where the sidecar host stands. */
    fun setHost(next: SidecarHostState) {
        host = next
        reconcile()
    }

    /** The open Sidecar, or null while none is. */
    fun setSidecar(next: S?) {
        sidecar = next
        reconcile()
    }

    /** Whether the screen shows. Hidden it reads nothing; each appearance reads again. */
    fun setVisible(next: Boolean) {
        if (closed || visible == next) {
            return
        }
        visible = next
        if (next) {
            readAll()
        } else {
            stopMailTimer()
            screen.pause()
            screen.render()
        }
    }

    /** Try again: reads everything again, and waits for the sdk's mail again. */
    fun retry() {
        mailWaitOver = false
        stopMailTimer()
        readAll()
        screen.render()
    }

    /** The screen is gone: closes the controller, after which nothing updates. */
    fun close() {
        if (closed) {
            return
        }
        closed = true
        visible = false
        closeController()
        stopMailTimer()
        screen.pause()
        forget("")
    }

    /** Whether [failure] is a Sidecar with no mail yet, which the screen still waits for. */
    fun waitsForMail(failure: BurnerFailure?): Boolean =
        failure?.code == BurnerFailure.CODE_NO_MAIL && !mailWaitOver

    /**
     * The sdk's mail is there. A read that found none since everything was
     * last read asked before it attached, and the sdk may have told that
     * attachment already, so everything is read once more after this answer
     * is taken.
     */
    fun mailFound() {
        mailWaitOver = false
        stopMailTimer()
        if (!mailMissing) {
            return
        }
        mailMissing = false
        val found = generation
        post {
            if (found == generation && visible && !closed) {
                readAll()
            }
        }
    }

    /**
     * Where [failure] is a Sidecar with no mail yet: everything is read again
     * once the sdk attaches a component or another read finds mail, and once
     * the settings' wait runs out, after which the screen says mail is not
     * ready. A hidden screen waits on nothing.
     */
    fun waitForMail(failure: BurnerFailure) {
        if (failure.code != BurnerFailure.CODE_NO_MAIL) {
            return
        }
        // past the wait too, so mail that attaches late is still read
        mailMissing = true
        if (mailWaitOver || !visible || mailTimer != null) {
            return
        }
        mailTimer = schedule(settings.mailWaitMillis) {
            mailTimer = null
            mailWaitOver = true
            readAll()
        }
    }

    /**
     * Asks the open controller; false with none. Its answer is taken on the
     * main thread, and dropped once that controller closed.
     */
    fun <T> call(ask: (opened: C, answer: (T) -> Unit) -> Unit, take: (T) -> Unit): Boolean {
        val opened = controller ?: return false
        val asked = generation
        ask(opened) { answer -> post { if (asked == generation) take(answer) } }
        return true
    }

    /**
     * Asks the open controller for something the person did; false with none.
     * Its answer says what became of it even where a background closed the
     * controller meanwhile, as long as it is the same person's.
     */
    fun <T> act(ask: (opened: C, answer: (T) -> Unit) -> Unit, take: (T) -> Unit): Boolean {
        val opened = controller ?: return false
        val asker = owner
        ask(opened) { answer -> post { if (!closed && asker == owner) take(answer) } }
        return true
    }

    /** A local mail action can report one live approval before its terminal answer. Drop old answers,
     * and withdraw a wait that first reached the app after the original owner was forgotten. */
    fun mailAction(
        ask: (C, (BurnerPendingApproval) -> Unit, (SidecarAnswer) -> Unit) -> Unit,
        pending: (BurnerPendingApproval) -> Unit,
        take: (SidecarAnswer) -> Unit,
    ): Boolean {
        val opened = controller ?: return false
        val epoch = ownerEpoch
        ask(
            opened,
            { wait -> post { if (!closed && epoch == ownerEpoch) pending(wait) else wait.withdraw() } },
            { answer -> post { if (!closed && epoch == ownerEpoch) take(answer) } },
        )
        return true
    }

    /** One kind of read: at most one at a time, and one more after it where it was asked meanwhile. */
    fun <T> reads(
        ask: (opened: C, answer: (BurnerRead<T>) -> Unit) -> Unit,
        take: (BurnerRead<T>) -> Unit,
    ): Reads<T> = Reads(ask, take).also { allReads.add(it) }

    // opens, closes or keeps the controller for where the host stands
    private fun reconcile() {
        if (closed) {
            return
        }
        val wanted = if (sidecarSurfaceRuns(host)) sidecar else null
        if (wanted !== openSidecar) {
            closeController()
            if (wanted != null) {
                open(wanted)
            }
        }
        if (sidecarSurfaceForgets(host)) {
            forget("")
        }
        screen.render()
    }

    private fun open(next: S) {
        generation += 1
        val opened = generation
        val nextController = openController(next) { block -> post { if (opened == generation) block() } }
        controller = nextController
        openSidecar = next
        mailMissing = false
        mailWaitOver = false
        // a sidecar without an id could be anyone's
        if (nextController.owner.isEmpty() || nextController.owner != owner) {
            forget(nextController.owner)
        }
        // listened to before the first read, so an attachment between the two is not missed
        nextController.watchComponents { post { if (opened == generation) onComponentsChanged() } }
        screen.refresh()
    }

    // the sdk attached a component to the open sidecar: where a read found no
    // mail, everything is read again, and a read still out, which may have
    // asked before the attachment, reads once more when it answers
    private fun onComponentsChanged() {
        if (closed || !visible) {
            return
        }
        if (mailMissing) {
            readAll()
        } else {
            allReads.forEach { it.againIfOut() }
        }
    }

    // reads everything, which asks again each read that found no mail
    private fun readAll() {
        mailMissing = false
        screen.refresh()
    }

    private fun closeController() {
        val opened = controller ?: return
        controller = null
        openSidecar = null
        generation += 1
        allReads.forEach { it.drop() }
        stopMailTimer()
        screen.pause()
        opened.close()
    }

    // drops all that is held of the person, and holds [nextOwner]'s from now
    private fun forget(nextOwner: String) {
        ownerEpoch += 1
        owner = nextOwner
        screen.forget()
    }

    private fun stopMailTimer() {
        mailTimer?.cancel()
        mailTimer = null
    }

    inner class Reads<T>(
        private val ask: (opened: C, answer: (BurnerRead<T>) -> Unit) -> Unit,
        private val take: (BurnerRead<T>) -> Unit,
    ) {
        private var reading: Any? = null
        private var again = false

        fun read() {
            // a hidden screen reads nothing: its next appearance does
            if (controller == null || !visible) {
                return
            }
            if (reading != null) {
                again = true
                return
            }
            val requested = Any()
            reading = requested
            call(ask) { answer ->
                if (reading !== requested) return@call
                reading = null
                take(answer)
                screen.answered()
                if (again) {
                    again = false
                    read()
                }
            }
        }

        /** One still out may have asked before the sdk attached mail: it reads once more when it answers. */
        fun againIfOut() {
            if (reading != null) {
                again = true
            }
        }

        /** Discards the in-flight answer and permits a fresh request. */
        fun drop() {
            reading = null
            again = false
        }
    }
}

/** A block run later in [scope], dropped with it. */
internal fun burnerSchedule(scope: CoroutineScope): BurnerSchedule = { delayMillis, block ->
    val job = scope.launch {
        delay(delayMillis)
        block()
    }
    BurnerTimer { job.cancel() }
}
