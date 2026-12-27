package com.bringyour.network.sidecar

import com.bringyour.sdk.Sdk
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume

/*
 * The app's wake pushes (§18.7's Wake pushes; D-SDK-16; owner decisions 88
 * and 783; ANDROID-UI.md L26), in two parts that hold no platform type, so the
 * JVM tests drive both over fakes:
 *
 * - The token ([SidecarPushRegistration]): once the app's Sidecar runs, at
 *   each launch and at each new token while it stays open, the flavor's
 *   [SidecarPushTokenSource] is asked for its vendor token and the Sidecar's
 *   SetPushToken posts it, so the server's push sender can wake this
 *   sidecar's client. A flavor without Play services has no source
 *   ([NoSidecarPushTokens]): nothing is posted, no wake comes, and the sidecar
 *   runs only while the app is open. The token is the vendor registration's
 *   credential (I-7): it goes to the sdk alone, and nothing here prints,
 *   logs or keeps it.
 * - The wakes: a vendor message's data fields, §18.7's {"t": class, "v":
 *   version} (classifyWake), name a topic class. Those of approvals, mail, the
 *   team and the core are the sdk host's own, which opens a Sidecar for them and
 *   answers what to show ([SidecarNoticeWakes]). Support's runs its call,
 *   Support().Wake (owner decision 783), in the open Sidecar ([SidecarWakes]):
 *   the app's in the foreground, else the one the host lets run for it in a
 *   window the OS granted ([SdkSidecarHost.setWakeWindow]), which ends with the
 *   call.
 */

/**
 * What the app's wake pushes are held to (QD-702: no limit is a constant).
 * Its defaults are [default]'s alone. They are readings, not measurements: a
 * wake's window is the one the vendor's message grants, which only a device
 * run with the play flavor's messaging service shows.
 */
data class SidecarPushSettings(
    // how long a wake in the background waits for its window's Sidecar to
    // open, in milliseconds: it opens from its own state directory and needs
    // no network, so 15 s
    val wakeOpenTimeoutMillis: Long,
    // how long a wake holds its window at most, from its message to its end,
    // in milliseconds: the open, the sdk's Wake and the settle below. The
    // sdk's, one number for every phone
    val wakeBudgetMillis: Long,
    // how long after Support's Wake answered a window still waits for the
    // notifications its read raised, in milliseconds: they come on the
    // listener's own goroutine behind a queue (sdk sidecar_support_notify.go),
    // so the answer can come first
    val wakeNoticeSettleMillis: Long,
    // how many reads one window runs at most: the first, and one more for
    // every wake of its class that came while one ran, folded into one
    val wakeRoundCount: Int,
) {
    companion object {
        fun default() = SidecarPushSettings(
            wakeOpenTimeoutMillis = 15_000,
            wakeBudgetMillis = Sdk.SidecarAppWakeWindowMillis,
            wakeNoticeSettleMillis = 2_000,
            wakeRoundCount = 2,
        )
    }
}

/** What a [SidecarPushTokenSource] answers. */
sealed interface SidecarPushToken {
    // the vendor's current registration token. Never printed: its toString
    // names no part of it
    class Token(val value: String) : SidecarPushToken {
        override fun toString(): String = "Token"
    }

    // no token now, for reason (this build has no push service, the vendor
    // could not be reached): nothing is posted, and what the server holds stays
    data class None(val reason: String) : SidecarPushToken

    // the vendor's registration was deleted: the server's copy is deleted too
    data object Deleted : SidecarPushToken
}

/** The flavor's vendor push registration: Firebase Messaging on the play flavor, with the owner's project in its build. */
interface SidecarPushTokenSource {
    // the sdk's name of the vendor, "fcm" (Sdk.SidecarPushPlatformFcm); "" for
    // a source with no vendor, which is never asked for a token
    val platform: String

    // the current token, answered once, on any thread
    fun token(answer: (SidecarPushToken) -> Unit)

    // calls changed, on any thread, at each new token (the messaging
    // service's onNewToken) until the returned function is called
    fun watch(changed: () -> Unit): () -> Unit

    // the person signs out: the vendor deletes the token, at once or as soon as there is a network, and it is never answered
    // again. It is on file as this returns, so the end of the process loses nothing. Any thread
    fun drop() {}
}

/** The source of a flavor without a push service: no token, ever. */
class NoSidecarPushTokens(private val reason: String) : SidecarPushTokenSource {
    override val platform: String = ""

    override fun token(answer: (SidecarPushToken) -> Unit) = answer(SidecarPushToken.None(reason))

    override fun watch(changed: () -> Unit): () -> Unit = {}

    companion object {
        // a flavor that ships without Play services (github, the dapps)
        const val REASON_NO_PUSH_SERVICE = "no_push_service"

        // the play flavor built without the owner's Firebase project (its
        // google-services.json values; ANDROID-UI.md section 8's owner steps):
        // Firebase Messaging is in its build, but no token is made
        const val REASON_NO_FIREBASE = "no_firebase"
    }
}

/** The app's open Sidecar as the token's target (the sdk's Sidecar.SetPushToken). */
interface SidecarPushTarget {
    // sets this sidecar's wake token for platform, "" deleting it; answers
    // once, on any thread, naming no token
    fun setPushToken(platform: String, token: String, answer: (SidecarAnswer) -> Unit)
}

/** Where the token stands, for the Developer screen and the tests. Never the token itself. */
sealed interface SidecarPushStatus {
    // no app Sidecar runs
    data object Idle : SidecarPushStatus

    // asking the source, or posting what it answered
    data object Registering : SidecarPushStatus

    // no token: no wake comes, and the sidecar runs only while the app is open
    data class ForegroundOnly(val reason: String) : SidecarPushStatus

    // the sidecar's client holds this launch's token
    data object Registered : SidecarPushStatus

    // the vendor's registration was deleted, and so was the server's copy
    data object Deleted : SidecarPushStatus

    // the sdk refused the post, with its code where it gave one
    data class Refused(val code: String, val message: String) : SidecarPushStatus
}

/**
 * Posts the flavor's push token through the app's open Sidecar: once the
 * Sidecar runs (online or offline: enrolled and unlocked), again at each new
 * token while it stays open, and again at the next launch. Main-thread
 * confined; every answer on another thread comes back through [post], and an
 * answer for a Sidecar since closed is dropped. One post at a time: a new
 * token during one is posted after it.
 */
class SidecarPushRegistration(
    private val source: SidecarPushTokenSource,
    // runs the block on the main thread, after what runs there now
    private val post: (() -> Unit) -> Unit,
    private val onStatus: (SidecarPushStatus) -> Unit = {},
) {
    private var target: SidecarPushTarget? = null
    private var runs = false
    // the target was posted to, or is being posted to, since it opened
    private var done = false
    private var inFlight = false
    private var again = false
    // the target's person has signed out, and it is still to close
    private var left = false
    private var generation = 0L
    private var unwatch: (() -> Unit)? = null

    var status: SidecarPushStatus = SidecarPushStatus.Idle
        private set

    /** The app's open Sidecar, or null with none. */
    fun setTarget(next: SidecarPushTarget?) {
        if (target === next) {
            return
        }
        generation += 1
        target = next
        left = false
        done = false
        inFlight = false
        again = false
        if (next == null) {
            stopWatching()
            setStatus(SidecarPushStatus.Idle)
            return
        }
        if (source.platform.isEmpty()) {
            // a source with no vendor is never asked: nothing to post
            source.token { answer ->
                post {
                    if (target === next) {
                        setStatus(
                            SidecarPushStatus.ForegroundOnly(
                                (answer as? SidecarPushToken.None)?.reason ?: NoSidecarPushTokens.REASON_NO_PUSH_SERVICE,
                            ),
                        )
                    }
                }
            }
            return
        }
        if (unwatch == null) {
            unwatch = source.watch { post { onNewToken() } }
        }
        register()
    }

    /** Whether the open Sidecar runs (sidecarSurfaceRuns): a post before then would be refused. */
    fun setRuns(next: Boolean) {
        if (runs == next) {
            return
        }
        runs = next
        register()
    }

    /** Ends it: nothing more is posted. */
    fun close() {
        setTarget(null)
    }

    /** The person signs out: no token is asked for or posted for the Sidecar that is still open. */
    fun leave() {
        generation += 1
        done = true
        inFlight = false
        again = false
        left = true
        setStatus(SidecarPushStatus.Idle)
    }

    private fun onNewToken() {
        if (target == null || left) {
            return
        }
        if (inFlight) {
            again = true
            return
        }
        done = false
        register()
    }

    private fun register() {
        val opened = target ?: return
        if (!runs || done || inFlight || source.platform.isEmpty()) {
            return
        }
        done = true
        inFlight = true
        val asked = generation
        setStatus(SidecarPushStatus.Registering)
        source.token { answer -> post { onToken(asked, opened, answer) } }
    }

    private fun onToken(asked: Long, opened: SidecarPushTarget, answer: SidecarPushToken) {
        if (asked != generation) {
            return
        }
        when (answer) {
            is SidecarPushToken.None -> {
                // what the server holds stays: a vendor that could not be
                // reached now is no reason to stop the wakes
                finish(SidecarPushStatus.ForegroundOnly(answer.reason))
            }
            is SidecarPushToken.Token -> opened.setPushToken(source.platform, answer.value) { result ->
                post { onPosted(asked, result, SidecarPushStatus.Registered) }
            }
            SidecarPushToken.Deleted -> opened.setPushToken(source.platform, "") { result ->
                post { onPosted(asked, result, SidecarPushStatus.Deleted) }
            }
        }
    }

    private fun onPosted(asked: Long, result: SidecarAnswer, posted: SidecarPushStatus) {
        if (asked != generation) {
            return
        }
        finish(
            when (result) {
                is SidecarAnswer.Done -> posted
                is SidecarAnswer.Refused -> SidecarPushStatus.Refused(result.code, result.message)
                // a token is no outward action a person approves: one that waits was not set
                is SidecarAnswer.ApprovalPending,
                is SidecarAnswer.CosignsPending -> SidecarPushStatus.Refused("", "")
            },
        )
    }

    private fun finish(next: SidecarPushStatus) {
        inFlight = false
        setStatus(next)
        if (again) {
            again = false
            done = false
            register()
        }
    }

    private fun stopWatching() {
        unwatch?.invoke()
        unwatch = null
    }

    private fun setStatus(next: SidecarPushStatus) {
        if (status == next) {
            return
        }
        status = next
        onStatus(next)
    }
}

/**
 * Whether a wake may ask for a Sidecar: the gate is open. A wake that starts
 * the app's process comes before the host has the signed-in device back, so
 * no sign-in yet is no answer: the wake waits for its window, which opens once
 * the device is back if this sign-in's sidecar is enrolled, and ends
 * NOT_OPENED otherwise.
 */
internal fun sidecarWakeMayRun(host: SidecarHostState): Boolean = host != SidecarHostState.Off

/** How a vendor wake ended. */
enum class SidecarWakeEnd {
    // its class's call ran and answered
    RAN,

    // the data is no wake of §18.7's form: nothing ran
    NOT_A_WAKE,

    // a class that nothing here runs
    NOT_BUILT,

    // the sidecar does not run here: the gate is closed, or nobody it knows is signed in
    OFF,

    // the sidecar is locked, or the phone wasn't unlocked since it started: nothing was read, and it is told after the unlock
    LOCKED,

    // the call answered a refusal
    REFUSED,

    // no Sidecar opened for it in time, as where this sign-in's sidecar is not enrolled
    NOT_OPENED,

    // its Sidecar closed before the call answered
    CLOSED,

    // it ran past its budget
    TIMED_OUT,

    // the OS took the window back
    STOPPED,

    // a wake of another class holds the window
    BUSY,
}

/**
 * Runs one wake through [start] on [main], the thread SidecarWakes is confined
 * to, and answers how it ended. Cancelled, as when the OS stops the work, it
 * stops the wake through the returned timer, on [post]'s thread.
 */
internal suspend fun runSidecarWake(
    main: CoroutineContext,
    post: (() -> Unit) -> Unit,
    start: (done: (SidecarWakeEnd) -> Unit) -> SidecarTimer,
): SidecarWakeEnd = withContext(main) {
    suspendCancellableCoroutine { continuation ->
        val timer = start { end ->
            if (continuation.isActive) {
                continuation.resume(end)
            }
        }
        continuation.invokeOnCancellation { post { timer.cancel() } }
    }
}

/** Runs one class's wake in an open Sidecar. */
fun interface SidecarWakeHandler<S : Any> {
    /**
     * Runs a wake in [sidecar] and answers once, on any thread. In a window
     * ([inWindow]) no screen listens, so the handler hears and shows what
     * the call raises itself. The returned timer stops it early, after which
     * its answer is dropped.
     */
    fun run(sidecar: S, inWindow: Boolean, answer: (SidecarAnswer) -> Unit): SidecarTimer
}

/**
 * One vendor wake at a time (the file's comment), over the host's open
 * Sidecars. Main-thread confined; deterministic: its timers come from
 * [schedule], so its test runs them by hand.
 *
 * In the foreground the app's Sidecar runs the wake and nothing more opens.
 * In the background it asks the host for a window ([setWindow]) and runs the
 * wake once the window's Sidecar opens, or a search window's, which runs the
 * core too; it lets the window go as it ends, however it ends. A wake of the
 * same class while one runs is folded into it: the running one reads once
 * more after its read, up to the settings' rounds, so a reply that came
 * during the first read is not missed. A wake of another class waits for
 * nothing: no other class runs here.
 */
internal class SidecarWakes<S : Any>(
    private val handlers: Map<WakeClass, SidecarWakeHandler<S>>,
    private val setWindow: (open: Boolean) -> Unit,
    private val schedule: SidecarSchedule,
    // runs a block on the main thread, after what runs there now
    private val post: (() -> Unit) -> Unit,
    private val settings: SidecarPushSettings,
) {
    private inner class Wake(val wakeClass: WakeClass, val handler: SidecarWakeHandler<S>) {
        val done = mutableListOf<(SidecarWakeEnd) -> Unit>()
        var budget: SidecarTimer? = null
        var opening: SidecarTimer? = null
        var windowAsked = false
        // the Sidecar it runs on, and the run, while one runs
        var sidecar: S? = null
        var run: SidecarTimer? = null
        var rounds = 0
        var again = false
    }

    private var hostRuns = false
    private var appSidecar: S? = null
    private var windowSidecar: S? = null
    private var wake: Wake? = null

    /** Whether the sidecar may run here (sidecarWakeMayRun): the gate is open. */
    fun setHostRuns(next: Boolean) {
        hostRuns = next
        if (!next) {
            wake?.let { end(it, SidecarWakeEnd.OFF) }
        }
    }

    /** The app's open Sidecar, null with none. */
    fun setAppSidecar(next: S?) {
        if (appSidecar === next) {
            return
        }
        appSidecar = next
        follow()
    }

    /** A window's open Sidecar, a wake's or a search's, null with none. */
    fun setWindowSidecar(next: S?) {
        if (windowSidecar === next) {
            return
        }
        windowSidecar = next
        follow()
    }

    /**
     * Runs the wake [data] names, the vendor message's data fields; [done]
     * says how it ended, once, on the main thread. The returned timer stops
     * it, as when the OS takes the window back.
     */
    fun wake(data: Map<String, String>, done: (SidecarWakeEnd) -> Unit): SidecarTimer {
        val hint = classifyWake(data)
        if (hint == null) {
            done(SidecarWakeEnd.NOT_A_WAKE)
            return SidecarTimer {}
        }
        val handler = handlers[hint.topicClass]
        if (handler == null) {
            done(SidecarWakeEnd.NOT_BUILT)
            return SidecarTimer {}
        }
        if (!hostRuns) {
            done(SidecarWakeEnd.OFF)
            return SidecarTimer {}
        }
        val running = wake
        if (running != null && running.wakeClass == hint.topicClass) {
            running.done.add(done)
            if (running.run != null) {
                running.again = true
            }
            return SidecarTimer { end(running, SidecarWakeEnd.STOPPED) }
        }
        if (running != null) {
            // one window at a time: another class's waits for its next vendor
            // message (support's alone runs here, so none waits)
            done(SidecarWakeEnd.BUSY)
            return SidecarTimer {}
        }
        val started = Wake(hint.topicClass, handler)
        started.done.add(done)
        wake = started
        started.budget = schedule(settings.wakeBudgetMillis) { end(started, SidecarWakeEnd.TIMED_OUT) }
        follow()
        return SidecarTimer { end(started, SidecarWakeEnd.STOPPED) }
    }

    // runs the wake on the Sidecar open for it, asking for a window where none is
    private fun follow() {
        val held = wake ?: return
        val running = held.sidecar
        if (running != null) {
            if (running !== appSidecar && running !== windowSidecar) {
                end(held, SidecarWakeEnd.CLOSED)
            }
            return
        }
        val open = appSidecar
        if (open != null) {
            start(held, open, inWindow = false)
            return
        }
        val window = windowSidecar
        if (window != null) {
            start(held, window, inWindow = true)
            return
        }
        if (!held.windowAsked) {
            held.windowAsked = true
            held.opening = schedule(settings.wakeOpenTimeoutMillis) { end(held, SidecarWakeEnd.NOT_OPENED) }
            setWindow(true)
        }
    }

    private fun start(held: Wake, sidecar: S, inWindow: Boolean) {
        held.opening?.cancel()
        held.opening = null
        held.sidecar = sidecar
        round(held, sidecar, inWindow)
    }

    private fun round(held: Wake, sidecar: S, inWindow: Boolean) {
        held.rounds += 1
        held.run = held.handler.run(sidecar, inWindow) { answer ->
            post { onAnswer(held, sidecar, inWindow, answer) }
        }
    }

    private fun onAnswer(held: Wake, sidecar: S, inWindow: Boolean, answer: SidecarAnswer) {
        if (wake !== held || held.sidecar !== sidecar) {
            return
        }
        held.run = null
        if (answer is SidecarAnswer.Done && held.again && held.rounds < settings.wakeRoundCount) {
            held.again = false
            round(held, sidecar, inWindow)
            return
        }
        end(held, if (answer is SidecarAnswer.Done) SidecarWakeEnd.RAN else SidecarWakeEnd.REFUSED)
    }

    private fun end(held: Wake, how: SidecarWakeEnd) {
        if (wake !== held) {
            return
        }
        wake = null
        held.budget?.cancel()
        held.opening?.cancel()
        held.run?.cancel()
        held.run = null
        if (held.windowAsked) {
            setWindow(false)
        }
        held.done.forEach { it(how) }
    }
}
