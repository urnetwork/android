package com.bringyour.network.sidecar

import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarAppWork

/** The person's sessions at work on this phone, as the sdk's host has them (SidecarAppWork). */
internal data class SidecarWork(
    // an Sdk.SidecarAppWork* state, "" before it began and with the app in front
    val stateId: String = "",
    val reasonId: String = "",
    val count: Int = 0,
    val onModel: Boolean = false,
    val mayGoOn: Boolean = false,
    // a notice of the end is wanted, and without a sound
    val notify: Boolean = false,
    val quiet: Boolean = false,
)

internal fun sidecarWorkOf(work: SidecarAppWork?): SidecarWork = work?.let {
    SidecarWork(it.stateId, it.reasonId, it.count.toInt(), it.onModel, it.mayGoOn, it.notify, it.quiet)
} ?: SidecarWork()

/**
 * The time that sessions on this phone go on in after their person left the
 * app or the screen went dark (sidecar_app_host_work.go). Android gives it to
 * a foreground service with a notice, which stands while they run and has a
 * button that pauses them. What may go on, and what ends it, is the sdk's.
 * Main thread.
 */
internal class SidecarWorkWindow(
    // starts and ends the service; start says whether Android lets it
    private val start: (SidecarWork) -> Boolean,
    private val stop: () -> Unit,
    private val showRunning: (SidecarWork) -> Unit,
    private val showEnd: (SidecarWork) -> Unit,
    private val takeEndAway: () -> Unit,
    // the sdk's: the time is there, or Android gives none
    private val begin: () -> Unit,
    private val refused: () -> Unit,
) {
    // sessions are to go on
    private var wanted = false

    // A service that was asked for must come to the front before it may be
    // stopped, or Android ends the process: between the two it is on its way
    private var onItsWay = false
    private var up = false

    // the notice as it stands, and the end that was told
    private var shown: SidecarWork? = null
    private var ended: SidecarWork? = null

    /** The person left the app, and the sdk knows it. */
    fun left(work: SidecarWork) {
        follow(work)
        if (wanted || work.stateId.isNotEmpty() || !work.mayGoOn || work.count == 0) return
        wanted = true
        shown = work
        if (onItsWay) return
        onItsWay = true
        if (!start(work)) failed()
    }

    /** The service is in front, with its notice. */
    fun started() {
        onItsWay = false
        up = true
        if (wanted) begin() else end()
    }

    /** Android refused the service, which is gone. */
    fun failed() {
        onItsWay = false
        up = false
        if (!wanted) return
        wanted = false
        refused()
    }

    /** What the sdk says now, each time its state changed. */
    fun follow(work: SidecarWork) {
        if (work.stateId == Sdk.SidecarAppWorkRunning) {
            if (wanted && work != shown) {
                shown = work
                showRunning(work)
            }
            return
        }
        // the sdk has not heard that the time is there
        if (work.stateId.isEmpty() && onItsWay && work.mayGoOn) return
        end()
        if (work.stateId.isEmpty()) return
        if (ended == null && work.notify) showEnd(work)
        ended = work
    }

    /** The app is in front again. */
    fun returned() {
        end()
        ended = null
        // one of an earlier start of the app too
        takeEndAway()
    }

    private fun end() {
        wanted = false
        shown = null
        if (up) {
            up = false
            stop()
        }
    }
}
