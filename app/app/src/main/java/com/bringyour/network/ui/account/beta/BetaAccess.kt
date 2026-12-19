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

    /** GET /sidecar/availability for the signed-in network: available or not, null when the read failed. */
    fun readAvailability(answer: (Boolean?) -> Unit)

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
 * The beta for this process: [BetaMembership]'s decision over the sdk, and
 * the sidecar gate it opens. Burner and Bot turn on only while the build has
 * the switch and the signed-in account is admitted with the server's sidecar
 * availability open for it (Q1); leaving turns them off by closing the gate,
 * which closes the Sidecar and keeps every file on the device (Q19: the host
 * deletes nothing at a close, SidecarLifecycle).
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

    private val membership = BetaMembership(testChannel)

    /** The account's beta, as the card, the tabs and the gate read it. */
    val status: StateFlow<BetaStatus> = membership.status

    // A dialog and any pending call belong to the sign-in that started it.
    private val actionState = MutableStateFlow(BetaAction.IDLE)
    val action: StateFlow<BetaAction> = actionState.asStateFlow()

    // the signed-in network as last followed
    private var networkId: String? = null

    // Each sign-in and successful action starts a new set of reads. Replies
    // from the previous set cannot expose links or reopen the gate.
    // A local generation marker. A delayed presentation can be discarded
    // without putting an account identifier in the UI or in an event.
    private val signIn = MutableStateFlow(Any())
    internal val activeSignIn: StateFlow<Any> = signIn.asStateFlow()
    private var pendingCall: Any? = null
    private var isCurrent: () -> Boolean = { false }
    private var planEpoch = Any()
    private var availabilityEpoch = Any()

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
        availabilityEpoch = Any()
        networkId = id
        actionState.value = BetaAction.IDLE
        membership.accountChanged(id)
        signIn.value = Any()
        settle()
    }

    /** Capture the owner before a balance read. Production follows no plan. */
    fun beginPlanRead(): ((EarlyAccessState) -> Unit)? {
        if (!testChannel || !isCurrent()) return null
        val id = networkId ?: return null
        val epoch = planEpoch
        return { state ->
            if (planEpoch === epoch && isCurrent()) {
                if (!state.isAdmitted) availabilityEpoch = Any()
                if (state.isAdmitted != status.value.state.isAdmitted || state.isWaitlisted != status.value.state.isWaitlisted) {
                    cancelLeave()
                }
                if (membership.planRead(id, state)) {
                    readAvailability(id)
                }
                settle()
            }
        }
    }

    /**
     * Request beta. [onAnswer] gets the server's answer on the main thread,
     * and reads the plan again when it was taken. Answers false, and sends
     * nothing, when the account cannot ask now. Main thread.
     */
    fun request(onAnswer: (BetaCallResult) -> Unit): Boolean {
        if (!isCurrent() || actionState.value == BetaAction.SENDING || status.value.state.view != EarlyAccessView.REQUEST) {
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
        val state = status.value.state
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
        val state = status.value.state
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
        if (owner === signIn.value && isCurrent() && status.value.state.view != EarlyAccessView.HIDDEN) {
            sdk.send(BetaEvent.CardShown)
        }
    }

    /** A member opened a beta link. */
    fun linkTapped(link: BetaLink): Boolean {
        val state = status.value.state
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
            availabilityEpoch = Any()
            if (result == BetaCallResult.GUEST) {
                networkId?.let { membership.planRead(it, EarlyAccessState(EarlyAccessView.GUEST)) }
            } else {
                membership.membershipChanged()
            }
            settle()
        }
        onAnswer(result)
    }

    private fun readAvailability(id: String) {
        if (!isCurrent() || !membership.startAvailabilityRead()) {
            return
        }
        val epoch = availabilityEpoch
        sdk.readAvailability { available ->
            post {
                if (availabilityEpoch !== epoch || !isCurrent()) return@post
                if (available == null) {
                    membership.availabilityFailed(id)
                } else {
                    membership.availabilityRead(id, available)
                }
                settle()
            }
        }
    }

    // the gate follows the decision: open while a member, closed otherwise
    private fun settle() {
        gate.setBetaMember(status.value.member, isCurrent)
    }

    private companion object {
        fun mainPoster(): (() -> Unit) -> Unit {
            val handler = Handler(Looper.getMainLooper())
            return { block -> handler.post(block) }
        }
    }
}
