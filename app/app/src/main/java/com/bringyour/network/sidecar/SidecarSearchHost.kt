package com.bringyour.network.sidecar

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarComponentsListener
import com.bringyour.sdk.SidecarSearch
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/*
 * Search's host on Android (§18.7's Conditions, foreground and Search
 * windows rows; D-SDK-23; owner decision 197). The Go core reads no platform
 * API, so the app tells each open Sidecar's search what it needs to know:
 *
 * - the phone's conditions, on each change: whether the network is
 *   unmetered (NET_CAPABILITY_NOT_METERED of the physical network, never of
 *   this app's own VPN), whether it is charging (BatteryManager.isCharging)
 *   and whether power saving is on (PowerManager.isPowerSaveMode). Before the
 *   first report the core counts the phone as metered and not charging.
 * - whether the app is in the foreground, at start and at each change.
 * - background windows: WorkManager's periodic work, which runs only while
 *   charging and on an unmetered network (SidecarSearchWorker), opens a small
 *   Sidecar in the background and calls RunBackgroundSync with its budget.
 *   The core checks the conditions itself again before each read.
 *
 * All of it runs only behind the sidecar gate. With the gate closed no
 * Sidecar opens, nothing is reported and no window is asked for.
 */

/**
 * What the search host is held to. Its defaults are the sdk's, one place for
 * every phone; WorkManager stops a worker at 10 minutes.
 */
data class SidecarSearchHostSettings(
    // how long a window waits for its Sidecar and its search
    val windowOpenTimeoutMillis: Long,
    // one window's budget
    val windowBudgetMillis: Long,
    // how long past its budget a window still waits for the sdk's answer
    val windowGraceMillis: Long,
    // how often a window is asked for
    val windowIntervalMillis: Long,
) {
    companion object {
        fun default() = SidecarSearchHostSettings(
            windowOpenTimeoutMillis = Sdk.SidecarAppSearchOpenMillis,
            windowBudgetMillis = Sdk.SidecarAppSearchWindowMillis,
            windowGraceMillis = Sdk.SidecarAppSearchGraceMillis,
            windowIntervalMillis = Sdk.SidecarAppSearchIntervalMillis,
        )
    }
}

/** The phone's state as search's policy reads it (§18.7's conditions row). */
data class SidecarSearchConditions(
    val unmetered: Boolean,
    val charging: Boolean,
    val lowPower: Boolean,
)

/** One open Sidecar's search, as the host speaks to it (the sdk's SidecarSearch). */
interface SidecarSearchSurface {
    fun setForeground(foreground: Boolean)

    fun setConditions(conditions: SidecarSearchConditions)

    // one OS-granted window, answered once on any thread
    fun runBackgroundSync(budgetMillis: Long, answer: (SidecarAnswer) -> Unit)
}

/** What tells the phone's conditions while it runs. */
interface SidecarSearchConditionsSource {
    // tells them now and at each change, on the main thread
    fun start(changed: (SidecarSearchConditions) -> Unit)

    fun stop()
}

/** A block to run later, which may be called off. */
fun interface SidecarTimer {
    fun cancel()
}

/** Runs a block on the main thread after a delay. */
typealias SidecarSchedule = (delayMillis: Long, block: () -> Unit) -> SidecarTimer

/**
 * Keeps one open Sidecar's search told of the phone (the file's comment).
 * Main-thread confined; deterministic, so its test drives it with fakes of
 * the sdk.
 *
 * The open Sidecar is the app's while it is in the foreground and a search
 * window's in the background; at most one is open. Its search is nil until
 * the sdk attaches it, a moment after the Sidecar opens or enrolls, and the
 * sdk says when (AN-51): the Sidecar's components are listened to before its
 * search is first looked for, so no attachment between the two is missed,
 * and it is looked for again at each attachment and whenever the host's
 * state changes. Nothing is looked for on time. Once found, it is told the
 * conditions and then the foreground, so the round the foreground starts
 * reads the right conditions. The conditions are read only while a Sidecar
 * is open.
 */
internal class SidecarSearchReports<S : Any>(
    // the Sidecar's search, null while the sdk has none
    private val surfaceOf: (sidecar: S) -> SidecarSearchSurface?,
    // calls changed on the main thread each time the sdk attaches a component
    // to the Sidecar, until the answer is called
    private val watchComponents: (sidecar: S, changed: () -> Unit) -> () -> Unit,
    private val conditionsSource: SidecarSearchConditionsSource,
    // the open Sidecar's search as it changes: found, or none
    private val onSurfaceChanged: (SidecarSearchSurface?) -> Unit,
    // reported to the surface first, so a window sees the SDK's new conditions
    private val onConditionsChanged: (SidecarSearchConditions?) -> Unit = {},
) {
    private var sidecar: S? = null
    private var foreground = false
    private var conditions: SidecarSearchConditions? = null
    private var reading = false

    // ends the listener on the open Sidecar's components
    private var unwatch: (() -> Unit)? = null

    /** The open Sidecar's search, null while none is found. */
    var surface: SidecarSearchSurface? = null
        private set

    /** The open Sidecar: the app's, a window's, or null with none. */
    fun setSidecar(next: S?) {
        if (sidecar === next) {
            return
        }
        sidecar = next
        stopWatching()
        setSurface(null)
        if (next == null) {
            if (reading) {
                reading = false
                conditionsSource.stop()
            }
            conditions = null
            onConditionsChanged(null)
            return
        }
        if (!reading) {
            reading = true
            conditionsSource.start(::onConditions)
        }
        unwatch = watchComponents(next) {
            if (sidecar === next) {
                lookAgain()
            }
        }
        find()
    }

    /** Whether the app is in the foreground. */
    fun setForeground(next: Boolean) {
        if (foreground == next) {
            return
        }
        foreground = next
        surface?.setForeground(next)
    }

    /** The host's state changed, or the sdk attached a component: a Sidecar without search may have one now. */
    fun lookAgain() {
        if (sidecar != null && surface == null) {
            find()
        }
    }

    private fun onConditions(next: SidecarSearchConditions) {
        if (!reading || conditions == next) {
            return
        }
        conditions = next
        surface?.setConditions(next)
        onConditionsChanged(next)
    }

    private fun find() {
        val open = sidecar ?: return
        // none yet: the sdk's next attachment looks again
        val found = surfaceOf(open) ?: return
        // the conditions first: the foreground starts a round that reads them
        conditions?.let { found.setConditions(it) }
        found.setForeground(foreground)
        setSurface(found)
    }

    private fun setSurface(next: SidecarSearchSurface?) {
        if (surface === next) {
            return
        }
        surface = next
        onSurfaceChanged(next)
    }

    private fun stopWatching() {
        unwatch?.invoke()
        unwatch = null
    }
}

/** How a background window ended. */
internal enum class SidecarSearchWindowEnd {
    // the sdk ran it, to its budget or to the end of the work
    RAN,

    // the sdk refused it, as where search does not run
    REFUSED,

    // no Sidecar with search opened in time
    NOT_OPENED,

    // its Sidecar closed before the sdk answered, as when the app came to the foreground
    CLOSED,

    // the sdk did not answer by the budget and its grace
    TIMED_OUT,

    // the OS took the window back, or the gate closed
    STOPPED,

    // another window was already open
    BUSY,
}

/**
 * One OS-granted window at a time (§18.7's Search windows row). Main-thread
 * confined; deterministic. A window asks the host for a Sidecar
 * ([setWindow]), runs RunBackgroundSync on its search with the settings'
 * budget once it has one, and lets the Sidecar go as it ends, however it
 * ends. In the foreground the app's own Sidecar serves, and the host opens
 * nothing more.
 */
internal class SidecarSearchWindows(
    private val setWindow: (open: Boolean) -> Unit,
    private val schedule: SidecarSchedule,
    // runs a block on the main thread, after what runs there now
    private val post: (() -> Unit) -> Unit,
    private val settings: SidecarSearchHostSettings,
) {
    private class Window(val done: (SidecarSearchWindowEnd) -> Unit) {
        var timer: SidecarTimer? = null

        // the search it runs on, null before it starts
        var surface: SidecarSearchSurface? = null
    }

    private var surface: SidecarSearchSurface? = null
    private var window: Window? = null
    private var eligible = false

    /** An OS window waits for the physical network's first capability report. */
    fun setConditions(conditions: SidecarSearchConditions?) {
        eligible = conditions != null && conditions.unmetered && conditions.charging && !conditions.lowPower
        window?.let { start(it) }
    }

    /** The open Sidecar's search (SidecarSearchReports), null while none is found. */
    fun setSurface(next: SidecarSearchSurface?) {
        surface = next
        val held = window ?: return
        val running = held.surface
        when {
            running == null -> start(held)
            running !== next -> end(held, SidecarSearchWindowEnd.CLOSED)
        }
    }

    /** Runs one window; [done] says how it ended, once. The answer stops it early. */
    fun run(done: (SidecarSearchWindowEnd) -> Unit): SidecarTimer {
        if (window != null) {
            done(SidecarSearchWindowEnd.BUSY)
            return SidecarTimer {}
        }
        val held = Window(done)
        window = held
        held.timer = schedule(settings.windowOpenTimeoutMillis) { end(held, SidecarSearchWindowEnd.NOT_OPENED) }
        setWindow(true)
        start(held)
        return SidecarTimer { end(held, SidecarSearchWindowEnd.STOPPED) }
    }

    private fun start(held: Window) {
        val found = surface ?: return
        if (window !== held || held.surface != null || !eligible) {
            return
        }
        held.surface = found
        held.timer?.cancel()
        held.timer = schedule(settings.windowBudgetMillis + settings.windowGraceMillis) {
            end(held, SidecarSearchWindowEnd.TIMED_OUT)
        }
        found.runBackgroundSync(settings.windowBudgetMillis) { answer ->
            post {
                end(held, if (answer is SidecarAnswer.Done) SidecarSearchWindowEnd.RAN else SidecarSearchWindowEnd.REFUSED)
            }
        }
    }

    private fun end(held: Window, how: SidecarSearchWindowEnd) {
        if (window !== held) {
            return
        }
        window = null
        held.timer?.cancel()
        held.timer = null
        setWindow(false)
        held.done(how)
    }
}

/**
 * The app's search host (the file's comment), over the sidecar host's open
 * Sidecar. A Hilt singleton the application starts right after the sidecar
 * host, so that at each background it reports the foreground ending before
 * the host closes the Sidecar: the process lifecycle tells its observers of a
 * stop in the reverse of the order they were added in.
 */
@Singleton
class SidecarSearchHost @Inject constructor(
    @ApplicationContext private val context: Context,
    private val host: SdkSidecarHost,
    private val gate: SidecarAppGate,
) {
    private val settings = SidecarSearchHostSettings.default()

    private val mainHandler = Handler(Looper.getMainLooper())

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val schedule: SidecarSchedule = { delayMillis, block ->
        val runnable = Runnable { block() }
        mainHandler.postDelayed(runnable, delayMillis)
        SidecarTimer { mainHandler.removeCallbacks(runnable) }
    }

    private val windows = SidecarSearchWindows(
        setWindow = { open ->
            host.setSearchWindow(if (open) settings.windowOpenTimeoutMillis + settings.windowBudgetMillis + settings.windowGraceMillis else 0)
        },
        schedule = schedule,
        post = { block -> mainHandler.post(block) },
        settings = settings,
    )

    private val reports = SidecarSearchReports<Sidecar>(
        surfaceOf = { sidecar -> runCatching { sidecar.search }.getOrNull()?.let { SdkSidecarSearchSurface(it) } },
        // the sdk calls the listener on a thread of its own: the reports hear
        // it on the main thread, and nothing throws back across the binding
        watchComponents = { sidecar, changed ->
            val sub = runCatching {
                sidecar.addComponentsListener(
                    SidecarComponentsListener { runCatching { mainHandler.post { changed() } } },
                )
            }.getOrNull()
            ({ runCatching { sub?.close() } })
        },
        conditionsSource = AndroidSearchConditions(context, mainHandler),
        onSurfaceChanged = { surface -> windows.setSurface(surface) },
        onConditionsChanged = { conditions -> windows.setConditions(conditions) },
    )

    private var started = false

    // the periodic work was asked for in this process
    private var scheduled = false

    /**
     * Follows the open Sidecar, the process's foreground and the gate from
     * now on. Main thread; once, after the sidecar host's start.
     */
    fun start() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "the search host starts on the main thread" }
        if (started) {
            return
        }
        started = true
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                reports.setForeground(true)
            }

            override fun onStop(owner: LifecycleOwner) {
                reports.setForeground(false)
            }
        })
        // at most one runs: the app's in the foreground, a window's in the background
        scope.launch {
            combine(host.frontSidecar, host.searchSidecar) { app, window -> app ?: window }
                .collect { sidecar -> reports.setSidecar(sidecar) }
        }
        scope.launch { host.state.collect { reports.lookAgain() } }
        scope.launch { gate.open.collect { open -> followGate(open) } }
    }

    /**
     * Runs one background window, for SidecarSearchWorker: until the sdk
     * answers, the window's time is up, or the OS takes it back (the
     * coroutine's cancel). Main thread. With the gate closed it runs nothing
     * and asks for no more windows.
     */
    internal suspend fun runWindow() {
        if (!gate.open.value) {
            SidecarSearchWorker.cancel(context)
            return
        }
        suspendCancellableCoroutine { continuation ->
            val run = windows.run { end ->
                Log.i(TAG, "[search]window ended: $end")
                if (continuation.isActive) {
                    continuation.resume(Unit)
                }
            }
            continuation.invokeOnCancellation { mainHandler.post { run.cancel() } }
        }
    }

    // the periodic work runs while the gate is open; a window that finds it
    // closed asks for none after (runWindow)
    private fun followGate(open: Boolean) {
        if (open) {
            if (!scheduled) {
                scheduled = SidecarSearchWorker.schedule(context, settings)
            }
        } else if (scheduled) {
            scheduled = false
            SidecarSearchWorker.cancel(context)
        }
    }

    private companion object {
        const val TAG = "SidecarSearchHost"
    }
}

/** [SidecarSearchSurface] over the sdk's SidecarSearch. None of its calls throws across the binding. */
private class SdkSidecarSearchSurface(private val search: SidecarSearch) : SidecarSearchSurface {
    override fun setForeground(foreground: Boolean) {
        runCatching { search.setForeground(foreground) }
    }

    override fun setConditions(conditions: SidecarSearchConditions) {
        runCatching { search.setConditions(conditions.unmetered, conditions.charging, conditions.lowPower) }
    }

    override fun runBackgroundSync(budgetMillis: Long, answer: (SidecarAnswer) -> Unit) {
        runCatching {
            search.runBackgroundSync(budgetMillis) { result, error -> answer(sidecarAnswerOf(result, error)) }
        }.onFailure { answer(SidecarAnswers.ofError(it.message)) }
    }
}
