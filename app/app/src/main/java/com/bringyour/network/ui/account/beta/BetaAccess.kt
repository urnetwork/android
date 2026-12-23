package com.bringyour.network.ui.account.beta

import android.os.Handler
import android.os.Looper
import com.bringyour.network.BuildConfig
import com.bringyour.network.sidecar.SidecarAppGate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What Account › Beta is doing besides showing the card. */
enum class BetaAction {
    // nothing in flight
    IDLE,

    // a request or a leave is on its way
    SENDING,

    // the leave's confirm is open
    CONFIRMING_LEAVE,

    // the server did not take the last call: the busy line, and the button again
    FAILED,
}

/** How the server answered a request or a leave. */
enum class BetaCallResult {
    // the server took it; the caller reads the plan again, which carries the
    // new state (no push, Q9)
    TAKEN,

    // the account is a guest, which cannot ask (Q18): show the guest state
    GUEST,

    // the server refused it for another reason (a closed program, the action limit)
    REFUSED,

    // no answer: the call failed on the way
    FAILED,
}

/**
 * The sdk's beta calls, with no sdk type in them, so a JVM test drives
 * [BetaAccess] over a fake. The calls' answers may arrive on any thread.
 */
interface BetaSdk {
    /**
     * Calls [onChange] on the main thread with the signed-in network id, at
     * once (before this returns, when called on the main thread) and at each
     * sign-in change, including replacement on the same network. The second
     * argument checks the captured device, client and sign-in generation,
     * even before the next main-thread notification. Null means signed out.
     */
    fun followNetwork(onChange: (String?, () -> Boolean) -> Unit)

    /** POST /early-access/request {program: sidecar}. */
    fun request(answer: (BetaCallResult) -> Unit)

    /** POST /early-access/leave {program: sidecar}. */
    fun leave(answer: (BetaCallResult) -> Unit)

    /** Sends one of the four closed-schema events, surface build. */
    fun send(event: BetaEvent)
}

/** The build's test-channel switch (app/app/build.gradle's urnetworkBetaTestChannel, QD-1902). */
object BetaChannel {
    /** On only in the Play testing build the owner's release step makes; off in every production build (Q15). */
    val testChannel: Boolean
        get() = BuildConfig.URNETWORK_BETA_TEST_CHANNEL

    /** A debug Play testing build also needs server admission. */
    val developerShellAllowed: Boolean
        get() = BuildConfig.DEBUG && !testChannel
}

/**
 * The beta for this process: where the signed-in account stands by its last
 * plan read, which the sidecar gate is told. The gate turns Burner and Bot on
 * only for an admitted account whose network the server has the sidecar open
 * for (Q1); leaving turns them off by closing it, which closes the Sidecar and
 * keeps every file on the device (Q19: the host deletes nothing at a close,
 * the sdk's SidecarAppHost). A read for the sign-in before is dropped, so one
 * account's admission never opens another's.
 *
 * Main-thread confined; the sdk's answers come back through [post].
 */
@Singleton
class BetaAccess(
    val testChannel: Boolean,
    private val sdk: BetaSdk,
    private val gate: SidecarAppGate,
    // runs the block on the main thread, after what is running there now
    private val post: (() -> Unit) -> Unit,
) {
    @Inject
    constructor(
        sdk: BetaSdk,
        gate: SidecarAppGate,
    ) : this(
        testChannel = BetaChannel.testChannel,
        sdk = sdk,
        gate = gate,
        post = mainPoster(),
    )

    private val statusFlow = MutableStateFlow(EarlyAccessState.HIDDEN)

    /**
     * The last plan read for the signed-in account. HIDDEN in a build without
     * the switch, before the first read, and for another account's read.
     */
    val status: StateFlow<EarlyAccessState> = statusFlow.asStateFlow()

    // A dialog and any pending call belong to the sign-in that started it.
    private val actionState = MutableStateFlow(BetaAction.IDLE)
    val action: StateFlow<BetaAction> = actionState.asStateFlow()

    // the signed-in network as last followed, and the gate's id of its sign-in
    private var networkId: String? = null
    private var signInId = 0L

    // Each sign-in and successful action starts a new set of reads. Replies
    // from the previous set cannot expose links or reopen the gate.
    // A local generation marker. A delayed presentation can be discarded
    // without putting an account identifier in the UI or in an event.
    private val signIn = MutableStateFlow(Any())
    internal val activeSignIn: StateFlow<Any> = signIn.asStateFlow()
    private var pendingCall: Any? = null
    private var isCurrent: () -> Boolean = { false }
    private var planEpoch = Any()

    init {
        // a production build follows nothing and asks nothing
        if (testChannel) {
            sdk.followNetwork(::accountChanged)
        }
    }

    private fun accountChanged(id: String?, current: () -> Boolean) {
        isCurrent = current
        pendingCall = null
        planEpoch = Any()
        networkId = id
        signInId = gate.signInId
        actionState.value = BetaAction.IDLE
        signIn.value = Any()
        // not told to the gate, which goes by its last answer for the account until the plan is read
        statusFlow.value = EarlyAccessState.HIDDEN
    }

    /** Capture the owner before a balance read. Production follows no plan. */
    fun beginPlanRead(): ((EarlyAccessState) -> Unit)? {
        if (!testChannel || !isCurrent()) return null
        networkId ?: return null
        val epoch = planEpoch
        return { state ->
            if (planEpoch === epoch && isCurrent()) {
                if (state.isAdmitted != status.value.isAdmitted || state.isWaitlisted != status.value.isWaitlisted) {
                    cancelLeave()
                }
                settle(state)
            }
        }
    }

    /**
     * Request beta. [onAnswer] gets the server's answer on the main thread,
     * and reads the plan again when it was taken. Answers false, and sends
     * nothing, when the account cannot ask now. Main thread.
     */
    fun request(onAnswer: (BetaCallResult) -> Unit): Boolean {
        if (!isCurrent() || actionState.value == BetaAction.SENDING || status.value.view != EarlyAccessView.REQUEST) {
            return false
        }
        actionState.value = BetaAction.SENDING
        val call = Any()
        pendingCall = call
        sdk.request { result ->
            post {
                if (pendingCall !== call || !isCurrent()) return@post
                pendingCall = null
                if (result == BetaCallResult.TAKEN) sdk.send(BetaEvent.Requested)
                answered(result, onAnswer)
            }
        }
        return true
    }

    /** Confirmation belongs only to the current account's waitlist or membership. */
    fun askLeave() {
        val state = status.value
        if (isCurrent() && actionState.value != BetaAction.SENDING && (state.isAdmitted || state.isWaitlisted)) {
            actionState.value = BetaAction.CONFIRMING_LEAVE
        }
    }

    fun cancelLeave() {
        if (actionState.value == BetaAction.CONFIRMING_LEAVE) {
            actionState.value = BetaAction.IDLE
        }
    }

    /**
     * Leave the waitlist or the beta, after its confirm. Burner and Bot turn
     * off as soon as the server takes it, before the plan is read again
     * ([onAnswer] reads it). Answers false, and sends nothing, when there is
     * nothing to leave. Main thread.
     */
    fun leave(onAnswer: (BetaCallResult) -> Unit): Boolean {
        val state = status.value
        if (!isCurrent() || actionState.value == BetaAction.SENDING || (!state.isAdmitted && !state.isWaitlisted)) {
            return false
        }
        actionState.value = BetaAction.SENDING
        val call = Any()
        pendingCall = call
        val fromBeta = state.isAdmitted
        sdk.leave { result ->
            post {
                if (pendingCall !== call || !isCurrent()) return@post
                pendingCall = null
                if (result == BetaCallResult.TAKEN) {
                    sdk.send(BetaEvent.Left(fromBeta = fromBeta))
                }
                answered(result, onAnswer)
            }
        }
        return true
    }

    /** A presentation posted before a plan or account change can arrive late. */
    fun cardShown(owner: Any) {
        if (owner === signIn.value && isCurrent() && status.value.view != EarlyAccessView.HIDDEN) {
            sdk.send(BetaEvent.CardShown)
        }
    }

    /** A member opened a beta link. */
    fun linkTapped(link: BetaLink): Boolean {
        val state = status.value
        if (!isCurrent() || !state.isAdmitted || link !in memberLinks(state)) return false
        link.platform.eventPlatform?.let { sdk.send(BetaEvent.LinkTapped(it)) }
        return true
    }

    private fun answered(result: BetaCallResult, onAnswer: (BetaCallResult) -> Unit) {
        actionState.value = when (result) {
            BetaCallResult.TAKEN, BetaCallResult.GUEST -> BetaAction.IDLE
            BetaCallResult.REFUSED, BetaCallResult.FAILED -> BetaAction.FAILED
        }
        if (result == BetaCallResult.TAKEN || result == BetaCallResult.GUEST) {
            planEpoch = Any()
            // Stay on Account › Beta for the confirming plan read. Nothing of
            // the old admission (especially its links) can remain on the card.
            settle(EarlyAccessState(if (result == BetaCallResult.GUEST) EarlyAccessView.GUEST else EarlyAccessView.REQUEST))
        }
        onAnswer(result)
    }

    // the gate reads the server again at each admitted plan read
    private fun settle(state: EarlyAccessState) {
        statusFlow.value = state
        gate.setBeta(
            when {
                state.isAdmitted -> "member"
                state.view == EarlyAccessView.HIDDEN -> "none"
                else -> "offered"
            },
            signInId,
        )
    }

    private companion object {
        fun mainPoster(): (() -> Unit) -> Unit {
            val handler = Handler(Looper.getMainLooper())
            return { block -> handler.post(block) }
        }
    }
}
