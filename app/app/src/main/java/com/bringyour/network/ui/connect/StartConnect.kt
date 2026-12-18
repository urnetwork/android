package com.bringyour.network.ui.connect

import com.bringyour.sdk.ConnectAdmissionCallback
import com.bringyour.sdk.ConnectStartGate

/**
 * The sdk's ConnectGesture* and ConnectAdmission* values (connect_start_gate.go),
 * as plain strings so the tests run without the native library.
 */
internal object StartGateValues {
    const val GESTURE_CONNECT_BUTTON = "CONNECT_BUTTON"
    const val GESTURE_TRAY = "TRAY"
    const val GESTURE_LOCATION = "LOCATION"
    const val ADMITTED = "ADMITTED"
    const val BLOCKED = "BLOCKED"
    const val WAITING = "WAITING"
    const val ENDED = "ENDED"
}

/**
 * The sdk's start gate as [StartConnect] asks it: the network space's
 * ConnectStartGate ([SdkStartGate]), or a test's fake.
 */
internal interface StartGate {
    /**
     * ConnectStartGate.admitConnect: ADMITTED or BLOCKED at once, or WAITING
     * while the sdk reads a stale balance, and then `onAnswer` once, with
     * ADMITTED, BLOCKED or ENDED, on the sdk's thread.
     */
    fun admitConnect(gesture: String, onAnswer: (String) -> Unit): String

    /** ConnectStartGate.cancelStartWait: the waiting gesture hears ENDED. */
    fun cancelStartWait()
}

/** The network space's start gate. */
internal class SdkStartGate(private val gate: ConnectStartGate) : StartGate {
    override fun admitConnect(gesture: String, onAnswer: (String) -> Unit): String =
        gate.admitConnect(gesture, ConnectAdmissionCallback { admission -> onAnswer(admission) })

    override fun cancelStartWait() {
        gate.cancelStartWait()
    }
}

/**
 * The connect surfaces' one way to the sdk's start gate (owner, 2026-12-08:
 * "Fix now, through the SDK"): the connect screen and the quick connect
 * surfaces (Quick Settings tile, launcher shortcuts, widget button) ask it for
 * every connect. The decision is the sdk's: out of balance a connect starts
 * nothing and the surface opens the upgrade screen, the latch outlives the
 * user's disconnect (the device clears the contract status with it), and a
 * location picked while held is a new connect too, with the connection left as
 * it is. A stale balance is read by the sdk first, for up to 5 s: the
 * surfaces show connecting from the tap ([waiting]) and are re-rendered
 * (`render`) on each change, so a refused start shows off again before its
 * surface opens the upgrade screen, and an admitted one shows the connection
 * it asked for. A newer connect ends the one waiting (the sdk answers it
 * ENDED), and a disconnect or a sign out ends it without connecting
 * ([cancel]). Every request is answered once, also a start that was ended: a
 * launcher shortcut's translucent trampoline finishes only on its answer. A
 * connection already requested never waits on the gate, unless the request is
 * a new connect (another location). Main thread only; [waiting] may be read
 * from any thread (the widgets render off the main thread).
 */
internal class StartConnect(
    /** The sdk's start gate of the current device's network space, null with no device. */
    private val gate: () -> StartGate?,
    /** Runs a function on the main thread: the sdk answers a start that waited on its own. */
    private val postMain: (() -> Unit) -> Unit,
    /** Re-renders the surfaces: they read [waiting] and the device. */
    private val render: () -> Unit,
) {
    private val listeners = mutableListOf<() -> Unit>()

    /** Observes the one app-level wait; each surface owns its subscription. */
    fun addListener(listener: () -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }

    // bumped by each start the gate holds and each cancel, so an answer for a
    // start replaced or ended since connects nothing
    private var generation = 0L
    private var waitingOwner: Any? = null

    /** A start waits on the sdk's balance read: the surfaces show connecting. */
    @Volatile
    var waiting = false
        private set

    /**
     * A surface's connect or disconnect, with the device's `connectEnabled`.
     * `apply` makes the request with whether the gate refused the start (the
     * quick connect step, which opens the upgrade screen for a refused one)
     * and its result goes to `onResult`, once. A start the gate ended before
     * it answered (a newer connect, a disconnect, a sign out) gets `ended()`.
     * `newConnect`: the request starts a connection even while one is
     * requested (another location), so the gate is asked then too.
     */
    fun <R> request(
        connectEnabled: Boolean,
        connect: Boolean,
        gesture: String,
        apply: (startConnectBlocked: Boolean) -> R,
        ended: () -> R,
        onResult: (R) -> Unit,
        owner: Any? = null,
        newConnect: Boolean = false,
    ) {
        if (!connect) {
            // the user's disconnect: a start waiting on its balance does not connect
            cancel()
            onResult(apply(false))
            return
        }
        if (connectEnabled && !newConnect) {
            // the connection the surface asks for is requested already
            onResult(apply(false))
            return
        }
        val startGate = gate()
        if (startGate == null) {
            // no device: nothing to gate, and nothing to connect
            onResult(apply(false))
            return
        }
        generation += 1
        val token = generation
        val admission = startGate.admitConnect(gesture) { answer ->
            postMain { answered(token, answer, apply, ended, onResult) }
        }
        // an answer at once also ends a start that waited before this one
        when (admission) {
            StartGateValues.ADMITTED -> {
                val result = apply(false)
                endWait()
                onResult(result)
            }
            StartGateValues.BLOCKED -> {
                endWait()
                onResult(apply(true))
            }
            else -> {
                // the sdk reads the balance first: connecting until it answers
                waitingOwner = owner
                setWaiting(true)
            }
        }
    }

    // The sdk's answer to a start that waited, on the main thread. A refused
    // start ends the wait before its surface opens the upgrade screen; an
    // admitted one makes its request first, so the surfaces never step back to
    // disconnected in between.
    private fun <R> answered(
        token: Long,
        answer: String,
        apply: (startConnectBlocked: Boolean) -> R,
        ended: () -> R,
        onResult: (R) -> Unit,
    ) {
        if (token != generation) {
            // replaced or ended since: it starts nothing
            onResult(ended())
            return
        }
        when (answer) {
            StartGateValues.ADMITTED -> {
                val result = apply(false)
                endWait()
                onResult(result)
            }
            StartGateValues.BLOCKED -> {
                endWait()
                onResult(apply(true))
            }
            else -> {
                endWait()
                onResult(ended())
            }
        }
    }

    /**
     * Ends a start waiting on its balance: it never connects, the surfaces
     * show off, and its request gets `ended()` once the sdk answers it.
     * Nothing when none waits.
     */
    fun cancel() {
        waitingOwner = null
        if (waiting) {
            generation += 1
            setWaiting(false)
        }
        gate()?.cancelStartWait()
    }

    /** Ends only this surface's wait when the surface itself goes away. */
    fun cancel(owner: Any) {
        if (waitingOwner === owner) cancel()
    }

    private fun endWait() {
        waitingOwner = null
        setWaiting(false)
    }

    private fun setWaiting(value: Boolean) {
        if (waiting == value) return
        waiting = value
        render()
        listeners.toList().forEach { it() }
    }
}

/** What the quick connect surfaces show: the tile's state and subtitle, the widget's button. */
internal enum class QuickConnectShown {
    OFF,
    /** A start waits on its balance, as the connect screen's connecting state. */
    CONNECTING,
    /** A connection is requested (the device's `connectEnabled`). */
    ON,
}

internal fun quickConnectShown(connectEnabled: Boolean, startWaiting: Boolean): QuickConnectShown = when {
    connectEnabled -> QuickConnectShown.ON
    startWaiting -> QuickConnectShown.CONNECTING
    else -> QuickConnectShown.OFF
}
