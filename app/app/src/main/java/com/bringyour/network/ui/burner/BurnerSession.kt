package com.bringyour.network.ui.burner

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarSurfaceForgets
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What a Burner screen's hold on the sdk's mail is held to (QD-702). Its
 * defaults are [default]'s alone.
 */
data class BurnerSessionSettings(
    // the sdk's mail attaches a moment after the Sidecar opens, and no call
    // says when (AN-51): tried again each second, 10 times, before a screen
    // says mail is not ready
    val mailRetryMillis: Long,
    val mailRetryMaxCount: Int,
) {
    companion object {
        fun default() = BurnerSessionSettings(mailRetryMillis = 1_000, mailRetryMaxCount = 10)
    }
}

/** What a Burner screen's controller is to its [BurnerSession]. */
internal interface BurnerSource {
    // this sidecar's id: whose mail it is. Another id is another sign-in's,
    // and nothing of one may show in the other
    val owner: String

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
 * It reads only while the screen shows, everything at each appearance. The
 * sdk does not say when its mail attaches (AN-51), so a Sidecar with none yet
 * is asked again a few times. An answer that comes after its controller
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
    private var mailTries = 0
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
            screen.refresh()
        } else {
            stopMailTimer()
            screen.pause()
            screen.render()
        }
    }

    /** Try again: reads everything again, and waits for the sdk's mail again. */
    fun retry() {
        mailTries = 0
        screen.refresh()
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
        failure?.code == BurnerFailure.CODE_NO_MAIL && mailTries < settings.mailRetryMaxCount

    /** The sdk's mail is there. */
    fun mailFound() {
        mailTries = 0
    }

    /** Reads everything again in a while where [failure] is a Sidecar with no mail yet. */
    fun waitForMail(failure: BurnerFailure) {
        if (!visible || !waitsForMail(failure)) {
            return
        }
        mailTries += 1
        stopMailTimer()
        mailTimer = schedule(settings.mailRetryMillis) {
            mailTimer = null
            screen.refresh()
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
        mailTries = 0
        // a sidecar without an id could be anyone's
        if (nextController.owner.isEmpty() || nextController.owner != owner) {
            forget(nextController.owner)
        }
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
