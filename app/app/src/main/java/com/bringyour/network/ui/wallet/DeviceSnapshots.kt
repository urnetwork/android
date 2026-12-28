package com.bringyour.network.ui.wallet

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/*
 * What the Top 200 spot and the convert screen share: an sdk view controller
 * whose snapshot says everything to draw, followed for the signed-in device,
 * and the words for the snapshot's text ids.
 */

/** One sdk view controller, its snapshots copied into plain values [S]. */
internal interface SnapshotController<S : Any> {
    /** The state now. */
    fun read(): S

    /** Ends the listener, then the controller. */
    fun close()
}

/**
 * Keeps one controller open for the device it was last given, and [state] its
 * newest snapshot: [empty] with no device. A snapshot of a former device's
 * controller, or one older than the newest shown, is dropped.
 *
 * Generic over the device so the JVM tests run it without the native sdk. Safe
 * for concurrent use: the device changes on DeviceManager's thread and the
 * snapshots come on the sdk's. [open] and the controller's calls are made
 * outside the lock.
 */
internal class DeviceSnapshots<D : Any, C : SnapshotController<S>, S : Any>(
    private val empty: S,
    private val versionOf: (S) -> Long,
    // opens a device's controller, which hands on each later state until its close
    private val open: (D, (S) -> Unit) -> C,
    // runs the first read off the caller's thread, which may be the main one
    private val inBackground: (() -> Unit) -> Unit,
) {
    private val stateLock = Any()
    private var device: D? = null
    private var current: C? = null
    // moves with each device, so a former controller's snapshots are dropped
    private var generation = 0L

    private val _state = MutableStateFlow(empty)
    val state: StateFlow<S> = _state.asStateFlow()

    /** The open controller, null with no device. */
    val controller: C?
        get() = synchronized(stateLock) { current }

    /** Follows [next]: closes the former device's controller and opens one for it. */
    fun setDevice(next: D?) {
        var previous: C? = null
        var nextGeneration = 0L
        synchronized(stateLock) {
            if (next === device) {
                return
            }
            device = next
            generation += 1
            nextGeneration = generation
            previous = current
            current = null
            _state.value = empty
        }
        previous?.close()
        if (next == null) {
            return
        }
        val opened = open(next) { snapshot -> publish(nextGeneration, snapshot) }
        val superseded = synchronized(stateLock) {
            if (generation == nextGeneration) {
                current = opened
                false
            } else {
                true
            }
        }
        if (superseded) {
            // a newer device came while this one's opened
            opened.close()
            return
        }
        inBackground { publish(nextGeneration, opened.read()) }
    }

    private fun publish(snapshotGeneration: Long, snapshot: S) {
        synchronized(stateLock) {
            // the first read and the listener's snapshots can cross
            if (snapshotGeneration == generation && (_state.value === empty || versionOf(_state.value) <= versionOf(snapshot))) {
                _state.value = snapshot
            }
        }
    }
}

/** The words for one of a snapshot's text ids: the resource and what it takes. */
internal sealed class SnapshotWords {
    data class Line(@StringRes val resId: Int, val args: List<Any> = emptyList()) : SnapshotWords()

    /** Words that depend on a count, which is also their argument. */
    data class Counted(@PluralsRes val resId: Int, val count: Long) : SnapshotWords()
}

@Composable
internal fun snapshotText(words: SnapshotWords): String = when (words) {
    is SnapshotWords.Line ->
        if (words.args.isEmpty()) stringResource(id = words.resId) else stringResource(id = words.resId, *words.args.toTypedArray())
    is SnapshotWords.Counted ->
        pluralStringResource(id = words.resId, count = words.count.toInt(), words.count)
}
