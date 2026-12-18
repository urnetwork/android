package com.bringyour.network.sidecar

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What the app's sidecar host is held to (QD-702: no limit is a constant).
 * Its defaults are [default]'s alone.
 */
data class SidecarHostSettings(
    // The Sidecar's memory budget, in bytes (SidecarSettings.MemoryBudgetByteCount):
    // 0 takes the android host class's, §18.4's 16 MiB.
    val memoryBudgetByteCount: Long,
    // Events kept for a collector of the host's events that falls behind,
    // past which the oldest go: the core's own queue holds 256 (the sdk's
    // sidecarEventSettings), and a screen reads GetState's state, not a count
    // of events, so a burst lost here loses nothing a screen draws.
    val eventBufferCount: Int,
    // How long after a Sidecar's Close the same instance may open again, in
    // milliseconds: Close returns before the core's teardown ends, its last
    // sealed writes among it, and no bound call says when it has (CloseAndWait
    // is Go only, AN-33), so a reopen waits this long rather than run a second
    // core on one state directory beside the first. 3 s, past a teardown's
    // usual second; AN-33's answer replaces the wait.
    val closeSettleMillis: Long,
) {
    companion object {
        fun default() = SidecarHostSettings(
            memoryBudgetByteCount = 0,
            eventBufferCount = 64,
            closeSettleMillis = 3_000,
        )
    }
}

/**
 * A network signed in on this device: who the sidecar runs for, through which
 * sign-in. A sign-in is one device client (each sign-in mints a new one), and
 * the device is the app's VPN component, which the sidecar enrolls as a child
 * of and hands forwarding's setup to.
 */
class SidecarAccount<D : Any>(
    // the network's id, as the sdk prints an Id
    val networkId: String,
    // the device client of this sign-in, as the sdk prints an Id
    val deviceClientId: String,
    val device: D,
) {
    /** One network through one device client, whichever device object carries it. */
    fun isSameSignIn(other: SidecarAccount<D>?): Boolean =
        other != null && networkId == other.networkId && deviceClientId == other.deviceClientId
}

/** What an open Sidecar runs, by why it is open. */
enum class SidecarSessionKind {
    // the app is open: everything the app's Sidecar runs
    APP,

    // an OS-granted search window, with the app in the background (§18.7):
    // search, with the mail component it needs to read mail's flags
    SEARCH_WINDOW,

    // An authentication activity may request one cold, mail-only read.
    FILL_WINDOW,

    // the window a vendor wake grants, with the app in the background (§18.7's
    // wake pushes; owner decision 783): the core alone, no component, for the
    // read the wake asks for, such as Support's
    WAKE_WINDOW,
}

/** The core's state and reason as GetState and GetStateReason name them. */
data class SidecarCoreState(
    val state: String,
    val reason: String,
)

/** What opens one network's Sidecar: the sdk's NewSidecarLocal in the app, a fake in the JVM tests. */
interface SidecarRuntime<D : Any> {
    /**
     * Opens [account]'s Sidecar as [instance], running what [kind] names, off
     * the main thread, and answers once, on any thread: its session, or why it
     * did not open. [listener] hears the session's events from the first it
     * can. Never throws.
     */
    fun open(
        account: SidecarAccount<D>,
        instance: String,
        kind: SidecarSessionKind,
        listener: SidecarSessionListener,
        answer: (SidecarOpenResult<D>) -> Unit,
    )
}

sealed interface SidecarOpenResult<D : Any> {
    class Opened<D : Any>(val session: SidecarSession<D>) : SidecarOpenResult<D>

    // the sdk's refusal, for the Developer screen
    class Failed<D : Any>(val message: String) : SidecarOpenResult<D>
}

/**
 * One open Sidecar (the sdk's Sidecar in the app). The answers come on any
 * thread; everything else returns at once.
 */
interface SidecarSession<D : Any> {
    fun coreState(): SidecarCoreState

    // "" before this sidecar has an id
    fun sidecarId(): String

    fun enroll(device: D, answer: (SidecarAnswer) -> Unit)

    fun setForwardingDevice(device: D)

    // Unlock(""): the key store's wrap
    fun unlock(answer: (SidecarAnswer) -> Unit)

    fun checkClock()

    // ends the Sidecar without waiting, keeping its state, and calls closed,
    // on any thread, once another Sidecar of the same instance may open
    fun close(closed: () -> Unit)
}

/** What a session tells the host, on any thread. */
interface SidecarSessionListener {
    fun onEvent(event: SidecarHostEvent)

    // the clock was set (ACTION_TIME_CHANGED) while the session is open
    fun onClockChanged()
}

/**
 * Which device client each network's sidecar last enrolled under: a new
 * sign-in, whose device client differs, enrolls the sidecar again as its
 * child (§5.8's re-pair). The sdk does not say whose child a sidecar is
 * (AN-29), so the app keeps it. Reads that fail answer null.
 */
interface SidecarEnrollmentRecords {
    fun enrolledUnder(networkId: String): String?

    fun recordEnrolled(networkId: String, deviceClientId: String)
}

/**
 * The instance a network's Sidecar runs as (§5.9's form: a lowercase letter or
 * digit, then up to 31 of those and dashes): the network id's 32 hex digits,
 * so each network has its own instance and state, and a sign-in to another
 * network never opens this one's (a reading: the sdk names no rule, AN-31).
 * Null for an id that is not a UUID as the sdk prints one.
 */
fun sidecarInstanceForNetwork(networkId: String): String? {
    val groups = networkId.split('-')
    if (groups.map { it.length } != listOf(8, 4, 4, 4, 12)) {
        return null
    }
    val digits = groups.joinToString("").lowercase()
    if (digits.any { it !in '0'..'9' && it !in 'a'..'f' }) {
        return null
    }
    return digits
}

/**
 * The app's sidecar host as a pure reconcile machine: given the gate, the
 * signed-in account, the process's foreground and the user's unlock, it opens
 * and closes the network's Sidecar through [runtime] and says where the
 * sidecar role stands. Main-thread confined: every answer and event the
 * runtime delivers on another thread comes back through [post], and one of a
 * session since closed is dropped. Deterministic: no clock and no thread of
 * its own, so its test drives it over a fake runtime.
 *
 * - The Sidecar runs only while the gate is open, a network is signed in on a
 *   device, the app is in the foreground and the user has unlocked the device
 *   since it started, and is closed otherwise, its state kept (owner decision
 *   197: the android host class never runs because the VPN runs; the state
 *   directory is in credential encrypted storage). A sign-out closes it and
 *   keeps its state: the core's own logout is not in the sdk (AN-23), so
 *   nothing here wipes it unsigned.
 * - In the background one thing opens it: a search window the OS granted
 *   ([setSearchWindow]; §18.7, and owner decision 197's "OS-granted windows"),
 *   for as long as the window lasts. Such a Sidecar attaches evs and mail
 *   ([SidecarSessionKind.SEARCH_WINDOW]). No screen sees it:
 *   the state stays paused, its events go nowhere, and it goes to
 *   [onWindowSessionChanged]. It opens only where this sign-in's sidecar is
 *   enrolled, and neither enrolls, unlocks nor hands over the VPN component,
 *   which are the open app's. The app coming to the foreground closes it and
 *   opens its own, as any other close and open.
 * - A vendor wake's window ([setWakeWindow]; §18.7's wake pushes) opens one the
 *   same way, the core alone ([SidecarSessionKind.WAKE_WINDOW]), under the
 *   same rules, and goes to [onWakeWindowSessionChanged]. An open search
 *   window serves a wake too, since its Sidecar runs the core; one that opens
 *   during a wake's window replaces that window's Sidecar, as any change of
 *   kind closes and opens.
 * - An instance opens only while nothing else of it is in flight: no open
 *   not yet answered, and no close not yet settled (the session's closed
 *   callback), so two cores never run on one state directory. A Sidecar that
 *   opens after its session was closed is closed at once, and holds the next
 *   open of its instance until that close settles.
 * - Each network has its own instance ([sidecarInstanceForNetwork]): another
 *   network's sign-in closes this one's and opens its own.
 * - At each open it hands the session its device's VPN component
 *   (SetForwardingDevice, at each start) and has the core read its clock again
 *   (CheckClock, at each foreground; the session also checks it at each clock
 *   change while open).
 * - It enrolls the sidecar (EnrollWithDevice) when it needs it, at most once a
 *   session: unenrolled before its first enrollment or for a reason a re-pair
 *   remedies (expired, refused, parent_lost), or still a child of an earlier
 *   sign-in's device client. A session the person ended (session_ended) waits
 *   for a new sign-in, a lost key store (keystore_lost) for the person, whom
 *   no sdk call asks yet (AN-30), and a revoked sidecar enrolls no more.
 * - A keychain still locked after the user unlocked gets one Unlock("") a
 *   session, and again at each unlock of the user's.
 * - An enrollment refused not_preview is Unavailable(not_preview) (AN-2); any
 *   other refusal Unavailable(enroll_refused), with the sdk's message, while
 *   the core stays unenrolled. The sdk carries api's code for neither yet
 *   (AN-28), so today every refusal reads enroll_refused.
 */
class SidecarLifecycle<D : Any>(
    private val runtime: SidecarRuntime<D>,
    private val records: SidecarEnrollmentRecords,
    // runs the block on the main thread, after what is running there now
    private val post: (() -> Unit) -> Unit,
    // each event of the open session, on the main thread
    private val onEvent: (SidecarHostEvent) -> Unit,
    // the app's open session as it changes: opened, or none
    private val onSessionChanged: (SidecarSession<D>?) -> Unit,
    // a search window's open session as it changes: opened, or none
    private val onWindowSessionChanged: (SidecarSession<D>?) -> Unit = {},
    // a wake window's open session as it changes: opened, or none
    private val onFillWindowSessionChanged: (SidecarSession<D>?) -> Unit = {},
    private val onWakeWindowSessionChanged: (SidecarSession<D>?) -> Unit = {},
) {
    private val stateFlow = MutableStateFlow<SidecarHostState>(SidecarHostState.Off)
    private val detailFlow = MutableStateFlow(SidecarHostDetail())

    val state: StateFlow<SidecarHostState> = stateFlow.asStateFlow()

    val detail: StateFlow<SidecarHostDetail> = detailFlow.asStateFlow()

    /** The lifecycle retires this exact handle at teardown entry, before the close settles. */
    internal fun isCurrentSession(expected: SidecarSession<D>): Boolean = session === expected

    // the inputs
    private var gateOpen = false
    private var account: SidecarAccount<D>? = null
    private var foreground = false
    private var userUnlocked = false
    // the OS granted a search window
    private var searchWindow = false
    private var fillWindow = false
    // the OS granted a vendor wake's window
    private var wakeWindow = false
    // the host itself ended: nothing opens again
    private var ended = false

    // changes at every open and close, so an answer or event of a session
    // since closed is told apart and dropped
    private var generation = 0L

    // the account whose Sidecar is wanted: waiting for its instance's close to
    // settle, opening, open or failed to open; null closed
    private var sessionAccount: SidecarAccount<D>? = null
    // its instance; null where the network id names none
    private var sessionInstance: String? = null
    // what it runs
    private var sessionKind = SidecarSessionKind.APP
    // the runtime is opening it
    private var opening = false
    // the open session; null while waiting, opening, failed or closed
    @Volatile
    private var session: SidecarSession<D>? = null
    // the instances with an open not yet answered or a close not yet settled,
    // with how many: none opens again until each has ended
    private val busyInstanceCounts = mutableMapOf<String, Int>()
    // why the last open for sessionAccount failed; it opens again at the next
    // foreground or sign-in, never in a loop
    private var openFailure: String? = null
    // the core's state as last read, and this sidecar's id with it
    private var coreState: SidecarCoreState? = null
    private var sidecarId = ""

    // this session's enrollment: in flight, tried, refused
    private var enrollInFlight = false
    private var enrollAttempted = false
    private var enrollRefusal: SidecarAnswer.Refused? = null

    // this session's Unlock(""), since the user's last unlock: tried, answered,
    // and its refusal
    private var unlockAttempted = false
    private var unlockAnswered = false
    private var unlockRefusal: SidecarAnswer.Refused? = null

    /** Whether the gate is open (SidecarAppGate). */
    fun setGateOpen(open: Boolean) {
        if (gateOpen == open) {
            return
        }
        gateOpen = open
        reconcile()
    }

    /** The signed-in account, or null signed out or with no device. */
    fun setAccount(next: SidecarAccount<D>?) {
        val current = account
        if (current === next ||
            (current != null && next != null && current.isSameSignIn(next) && current.device === next.device)
        ) {
            return
        }
        account = next
        reconcile()
    }

    /** Whether the app's process is in the foreground (ProcessLifecycleOwner). */
    fun setForeground(nextForeground: Boolean) {
        if (foreground == nextForeground) {
            return
        }
        foreground = nextForeground
        reconcile()
    }

    /** Whether the user has unlocked the device since it started (UserManager.isUserUnlocked). */
    fun setUserUnlocked(unlocked: Boolean) {
        if (userUnlocked == unlocked) {
            return
        }
        userUnlocked = unlocked
        if (unlocked) {
            // a keychain the lock kept closed gets its Unlock("") now
            unlockAttempted = false
            unlockAnswered = false
            unlockRefusal = null
        }
        reconcile()
    }

    /** A fill opens only for a sign-in already enrolled on this device. */
    fun setFillWindow(open: Boolean) {
        if (fillWindow != open) {
            fillWindow = open
            reconcile()
        }
    }

    /** Whether a search window the OS granted is open. In the foreground it changes nothing. */
    fun setSearchWindow(open: Boolean) {
        if (searchWindow == open) {
            return
        }
        searchWindow = open
        reconcile()
    }

    /** Whether a vendor wake's window the OS granted is open. In the foreground it changes nothing. */
    fun setWakeWindow(open: Boolean) {
        if (wakeWindow == open) {
            return
        }
        wakeWindow = open
        reconcile()
    }

    /** Ends the host: the Sidecar closes, keeping its state, and nothing opens again. */
    fun end() {
        ended = true
        reconcile()
    }

    private fun reconcile() {
        val target = account
        val kind = target?.let { wantedKind(it) }
        if (target == null || kind == null) {
            closeSession()
            publish()
            return
        }
        val running = sessionAccount
        if (running != null && (!running.isSameSignIn(target) || sessionKind != kind)) {
            closeSession()
        }
        val current = sessionAccount
        if (current == null) {
            startSession(target, kind)
        } else if (current.device !== target.device) {
            // the same sign-in on a new device object: the VPN component the
            // sidecar hands forwarding's setup to moved with it
            sessionAccount = target
            if (kind == SidecarSessionKind.APP) {
                session?.setForwardingDevice(target.device)
            }
        }
        openWhenSettled()
        evaluate()
        publish()
    }

    // what the Sidecar is to run now, null for closed
    private fun wantedKind(target: SidecarAccount<D>): SidecarSessionKind? = when {
        ended || !gateOpen || !userUnlocked -> null
        foreground -> SidecarSessionKind.APP
        // a window is no time to enroll: there is nothing to search or wake before
        !windowEnrolled(target) -> null
        fillWindow -> SidecarSessionKind.FILL_WINDOW
        searchWindow -> SidecarSessionKind.SEARCH_WINDOW
        wakeWindow -> SidecarSessionKind.WAKE_WINDOW
        else -> null
    }

    // a background window opens only where this sign-in's sidecar is enrolled
    private fun windowEnrolled(target: SidecarAccount<D>): Boolean =
        (searchWindow || wakeWindow || fillWindow) && records.enrolledUnder(target.networkId) == target.deviceClientId

    private fun startSession(target: SidecarAccount<D>, kind: SidecarSessionKind) {
        generation += 1
        sessionAccount = target
        sessionKind = kind
        sessionInstance = sidecarInstanceForNetwork(target.networkId)
        if (sessionInstance == null) {
            openFailure = "the network id names no sidecar instance"
        }
    }

    // opens the wanted Sidecar once nothing else of its instance is in flight
    private fun openWhenSettled() {
        val target = sessionAccount ?: return
        val instance = sessionInstance ?: return
        if (session != null || opening || openFailure != null || busyInstanceCounts.containsKey(instance)) {
            return
        }
        opening = true
        holdInstance(instance)
        val openGeneration = generation
        val listener = object : SidecarSessionListener {
            override fun onEvent(event: SidecarHostEvent) {
                post { onSessionEvent(openGeneration, event) }
            }

            override fun onClockChanged() {
                post { onSessionClockChanged(openGeneration) }
            }
        }
        runtime.open(target, instance, sessionKind, listener) { result ->
            post { onOpened(openGeneration, instance, result) }
        }
    }

    private fun onOpened(openGeneration: Long, instance: String, result: SidecarOpenResult<D>) {
        releaseInstance(instance)
        if (openGeneration != generation) {
            // closed or replaced while it opened: it closes at once, its state
            // kept, and its instance waits for that close to settle too; a
            // session waiting on the instance opens when nothing holds it
            (result as? SidecarOpenResult.Opened)?.session?.let { closeSettling(it, instance) }
            reconcile()
            return
        }
        opening = false
        when (result) {
            is SidecarOpenResult.Opened -> {
                val opened = result.session
                session = opened
                when (sessionKind) {
                    SidecarSessionKind.APP -> {
                        onSessionChanged(opened)
                        sessionAccount?.let { opened.setForwardingDevice(it.device) }
                        opened.checkClock()
                        readState()
                    }
                    SidecarSessionKind.FILL_WINDOW -> onFillWindowSessionChanged(opened)
                    SidecarSessionKind.SEARCH_WINDOW -> onWindowSessionChanged(opened)
                    SidecarSessionKind.WAKE_WINDOW -> onWakeWindowSessionChanged(opened)
                }
            }
            is SidecarOpenResult.Failed -> openFailure = result.message
        }
        publish()
    }

    private fun onSessionEvent(eventGeneration: Long, event: SidecarHostEvent) {
        // a window's events are for no screen
        if (eventGeneration != generation || sessionKind != SidecarSessionKind.APP) {
            return
        }
        onEvent(event)
        if (event.kind == SidecarHostEvent.KIND_STATE && session != null) {
            readState()
            publish()
        }
    }

    private fun onSessionClockChanged(eventGeneration: Long) {
        if (eventGeneration != generation || sessionKind != SidecarSessionKind.APP) {
            return
        }
        session?.checkClock()
    }

    // reads the core's state now, then acts on it
    private fun readState() {
        val opened = session ?: return
        val read = opened.coreState()
        coreState = read
        sidecarId = opened.sidecarId()
        if (read.state != SidecarHostState.CORE_STATE_UNENROLLED) {
            enrollRefusal = null
        }
        if (read.state != SidecarHostState.CORE_STATE_LOCKED) {
            unlockAnswered = false
            unlockRefusal = null
        }
        evaluate()
    }

    // starts the enrollment or the unlock the core's state asks for
    private fun evaluate() {
        val opened = session?.takeIf { sessionKind == SidecarSessionKind.APP } ?: return
        val target = sessionAccount ?: return
        val core = coreState ?: return
        val answerGeneration = generation
        if (core.state == SidecarHostState.CORE_STATE_LOCKED) {
            if (userUnlocked && !unlockAttempted) {
                unlockAttempted = true
                opened.unlock { answer -> post { onUnlockAnswer(answerGeneration, answer) } }
            }
            return
        }
        if (enrollmentDue(core, target)) {
            enrollAttempted = true
            enrollInFlight = true
            opened.enroll(target.device) { answer -> post { onEnrollAnswer(answerGeneration, target, answer) } }
        }
    }

    private fun enrollmentDue(core: SidecarCoreState, target: SidecarAccount<D>): Boolean {
        if (enrollInFlight || enrollAttempted) {
            return false
        }
        val newSignIn = records.enrolledUnder(target.networkId) != target.deviceClientId
        return when (core.state) {
            SidecarHostState.CORE_STATE_UNENROLLED -> when (core.reason) {
                "",
                SidecarHostState.CORE_REASON_EXPIRED,
                SidecarHostState.CORE_REASON_REFUSED,
                SidecarHostState.CORE_REASON_PARENT_LOST -> true
                // the person ended this sign-in's session: only a new sign-in enrolls again
                SidecarHostState.CORE_REASON_SESSION_ENDED -> newSignIn
                // keystore_lost waits for the person (AN-30); a reason the app
                // does not know is not taken for one a re-pair remedies
                else -> false
            }
            // enrolled under an earlier sign-in's device client: a re-pair
            // under this one's
            SidecarHostState.CORE_STATE_OFFLINE,
            SidecarHostState.CORE_STATE_ONLINE -> newSignIn
            // revoked enrolls no more; locked, and a state the app does not know, wait
            else -> false
        }
    }

    private fun onEnrollAnswer(answerGeneration: Long, target: SidecarAccount<D>, answer: SidecarAnswer) {
        if (answerGeneration != generation) {
            return
        }
        enrollInFlight = false
        enrollRefusal = when (answer) {
            is SidecarAnswer.Done -> {
                records.recordEnrolled(target.networkId, target.deviceClientId)
                null
            }
            is SidecarAnswer.Refused -> answer
            // an enrollment is not an outward action the gate holds: an answer
            // that waits did not enroll
            is SidecarAnswer.ApprovalPending,
            is SidecarAnswer.CosignsPending -> SidecarAnswer.Refused(code = "", message = "")
        }
        readState()
        publish()
    }

    private fun onUnlockAnswer(answerGeneration: Long, answer: SidecarAnswer) {
        if (answerGeneration != generation) {
            return
        }
        unlockAnswered = true
        unlockRefusal = answer as? SidecarAnswer.Refused
        readState()
        publish()
    }

    // closes the session, if any, keeping its state, and drops every answer
    // and event of it still to come
    private fun closeSession() {
        if (sessionAccount == null) {
            return
        }
        generation += 1
        val opened = session
        val instance = sessionInstance
        val kind = sessionKind
        session = null
        sessionAccount = null
        sessionInstance = null
        opening = false
        openFailure = null
        coreState = null
        sidecarId = ""
        enrollInFlight = false
        enrollAttempted = false
        enrollRefusal = null
        unlockAttempted = false
        unlockAnswered = false
        unlockRefusal = null
        if (opened != null && instance != null) {
            closeSettling(opened, instance)
            when (kind) {
                SidecarSessionKind.APP -> onSessionChanged(null)
                SidecarSessionKind.FILL_WINDOW -> onFillWindowSessionChanged(null)
                SidecarSessionKind.SEARCH_WINDOW -> onWindowSessionChanged(null)
                SidecarSessionKind.WAKE_WINDOW -> onWakeWindowSessionChanged(null)
            }
        }
    }

    // closes a session of instance, which opens again once the close settles
    private fun closeSettling(closing: SidecarSession<D>, instance: String) {
        holdInstance(instance)
        closing.close { post { onCloseSettled(instance) } }
    }

    private fun onCloseSettled(instance: String) {
        releaseInstance(instance)
        reconcile()
    }

    private fun holdInstance(instance: String) {
        busyInstanceCounts[instance] = (busyInstanceCounts[instance] ?: 0) + 1
    }

    private fun releaseInstance(instance: String) {
        val count = busyInstanceCounts[instance] ?: return
        if (count <= 1) {
            busyInstanceCounts.remove(instance)
        } else {
            busyInstanceCounts[instance] = count - 1
        }
    }

    private fun publish() {
        stateFlow.value = hostState()
        val core = coreState
        detailFlow.value = SidecarHostDetail(
            coreState = core?.state.orEmpty(),
            coreReason = core?.reason.orEmpty(),
            sidecarId = sidecarId,
            message = enrollRefusal?.message ?: unlockRefusal?.message ?: openFailure.orEmpty(),
        )
    }

    private fun hostState(): SidecarHostState {
        if (ended || !gateOpen) {
            return SidecarHostState.Off
        }
        if (account == null) {
            return SidecarHostState.NotSignedIn
        }
        if (!foreground) {
            return SidecarHostState.Paused
        }
        if (!userUnlocked) {
            return SidecarHostState.Locked
        }
        openFailure?.let {
            return SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_OPEN_FAILED, it)
        }
        val core = coreState ?: return SidecarHostState.Starting
        return when (core.state) {
            SidecarHostState.CORE_STATE_LOCKED ->
                if (unlockAnswered) {
                    // the user unlocked and the keychain stayed closed: the key
                    // store failed, which unlocking the phone will not fix
                    SidecarHostState.Unavailable(
                        SidecarHostState.UNAVAILABLE_KEYSTORE_FAILED,
                        unlockRefusal?.message.orEmpty(),
                    )
                } else {
                    SidecarHostState.Locked
                }
            SidecarHostState.CORE_STATE_UNENROLLED -> enrollRefusal?.let { refusal ->
                val code = if (refusal.code == SidecarHostState.UNAVAILABLE_NOT_PREVIEW) {
                    SidecarHostState.UNAVAILABLE_NOT_PREVIEW
                } else {
                    SidecarHostState.UNAVAILABLE_ENROLL_REFUSED
                }
                SidecarHostState.Unavailable(code, refusal.message)
            } ?: SidecarHostState.Unenrolled(core.reason)
            else -> SidecarHostState.fromCore(core.state, core.reason)
        }
    }
}
