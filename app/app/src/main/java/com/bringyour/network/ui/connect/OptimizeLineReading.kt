package com.bringyour.network.ui.connect

import com.bringyour.sdk.OptimizeSnapshot
import com.bringyour.sdk.OptimizeViewController
import com.bringyour.sdk.Sdk

/**
 * The Optimize line of the connect screen, right under "Connected to N
 * providers" (owner, 2026-12-26), as the sdk has it: the snapshot of its
 * OptimizeViewController, taken off the gomobile object value by value. One
 * tap tests the connected providers and replaces the slow ones, and after a
 * location change the sdk does it by itself. When the line shows, when it can
 * be tapped, the run with its overall progress, the result and how long it
 * stays are all the sdk's; the app has the words and the marks.
 */
data class OptimizeLineReading(
    // a later one for each change
    val version: Long,
    // off, nothing is drawn and nothing is read out; the line keeps its place
    val shown: Boolean,
    // one of Sdk.OptimizeState*
    val state: String,
    val canTap: Boolean,
    // the whole run, 0 to 1
    val progress: Double,
    // the run started by itself: only for the screen reader
    val automatic: Boolean,
    // one of Sdk.OptimizeResult*, "" unless done
    val result: String,
    val removedCount: Int,
    // the localizations' key of the words, "" for none
    val textKey: String,
)

/** Off the main thread: every value is a call over JNI. */
internal fun readOptimizeLine(vc: OptimizeViewController): OptimizeLineReading? =
    vc.snapshot?.let(::optimizeLineReading)

internal fun optimizeLineReading(snapshot: OptimizeSnapshot) = OptimizeLineReading(
    version = snapshot.version,
    shown = snapshot.shown,
    state = snapshot.state,
    canTap = snapshot.canTap,
    progress = snapshot.progress,
    automatic = snapshot.automatic,
    result = snapshot.result,
    removedCount = snapshot.removedCount.toInt(),
    textKey = snapshot.textKey,
)

/** The mark before the words. */
internal enum class OptimizeMark { GAUGE, RING, CHECK, NOTICE }

internal fun optimizeMark(line: OptimizeLineReading): OptimizeMark = when (line.state) {
    Sdk.OptimizeStateRunning -> OptimizeMark.RING
    Sdk.OptimizeStateDone -> if (line.result == Sdk.OptimizeResultFailed) OptimizeMark.NOTICE else OptimizeMark.CHECK
    else -> OptimizeMark.GAUGE
}

/**
 * Whether a screen reader is told the words of [line] as it takes the place
 * of [before]: the start of a run asked for with this line ([tapped]; one
 * that starts by itself, or in the Advanced panel, starts silently), and each
 * run's result once.
 */
internal fun optimizeLineSpoken(before: OptimizeLineReading?, line: OptimizeLineReading?, tapped: Boolean): Boolean =
    when {
        line == null || !line.shown || line.state == before?.state -> false
        line.state == Sdk.OptimizeStateRunning -> tapped && !line.automatic
        line.state == Sdk.OptimizeStateDone -> before?.state == Sdk.OptimizeStateRunning
        else -> false
    }
