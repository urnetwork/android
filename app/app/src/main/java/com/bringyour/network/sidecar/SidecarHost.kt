package com.bringyour.network.sidecar

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The app's sidecar host, as the tab and screen view models read it: the
 * sidecar role's state and its events, with no `com.bringyour.sdk` type in
 * them, so a JVM test drives any screen over a fake host.
 *
 * The app binds [SdkSidecarHost] (SidecarModule), which opens the sdk's
 * Sidecar while the gate is open, a network is signed in and the app is in
 * the foreground (owner decision 197), pauses it for a few minutes once the
 * person leaves (owner decision 1097), and hands the Sidecar itself to the
 * screens' sdk adapters through [SidecarSdkAccess], which no JVM test
 * touches. [UnavailableSidecarHost] is the host of a build that runs none.
 */
interface SidecarHost {
    val state: StateFlow<SidecarHostState>

    /**
     * Whether what a screen holds is of somebody who has left this device, or
     * whom the sign-in doesn't name. It can be so in any state: another person
     * can sign in while the app is away. The sdk decides it
     * (SidecarAppHostSnapshot.forgets), and it is never behind [state].
     */
    val forgets: StateFlow<Boolean>

    /**
     * Why Support has no Sidecar to write with, for its form
     * (ui/support/SupportForm.kt). The sdk decides it, and keeps it while the
     * Sidecar is on its way back (SidecarAppHostSnapshot.helpReasonId).
     */
    val help: StateFlow<SidecarHelp> get() = NoSidecarHelp

    /**
     * Whether this device is out of its network and still keeps the network's
     * storage (SidecarAppHostSnapshot.signedOutStorage): the person can get to
     * Storage, to export it, and to nothing else of the Sidecar.
     */
    val signedOutStorage: StateFlow<Boolean> get() = NoSignedOutStorage

    val events: SharedFlow<SidecarHostEvent>

    /** What the Developer screen shows beside the state. */
    val detail: StateFlow<SidecarHostDetail>
}

/**
 * The sidecar role's state: the core's five (§18.5's State: locked,
 * unenrolled, offline, online, revoked, with their reasons) and the app's own
 * before and around the core's.
 */
sealed interface SidecarHostState {
    // no sidecar here: the gate is closed, or this build has no host
    data object Off : SidecarHostState

    // the gate is open and no network is signed in
    data object NotSignedIn : SidecarHostState

    // the gate is open and a network is signed in, but the app is in the
    // background, where the sidecar role takes on no work (owner decisions
    // 197, 1097): what a screen holds stays for the way back
    data object Paused : SidecarHostState

    // the host is opening the Sidecar and has no state from the core yet
    data object Starting : SidecarHostState

    // the keychain is closed until the user unlocks the device (Direct Boot),
    // or its key store doesn't open it; with what asks again
    data class Locked(val retry: (() -> Unit)? = null) : SidecarHostState

    // the core's unenrolled, with its reason as the core names it: expired,
    // refused, parent_lost, session_ended or keystore_lost, or none before the
    // first enrollment; with what a person can do where only a new sign-in
    // mends it
    data class Unenrolled(val reason: String, val signIn: SidecarSignInAct? = null) : SidecarHostState

    // no device started the person's network yet: the set-up page does, and
    // nothing else runs before it; asked while this device is starting it
    data class SetUp(val asked: Boolean) : SidecarHostState

    // the network runs and this device isn't in it: the waiting page says who
    // lets it in, and takes the recovery code; by is a SidecarWaitingBy* id of
    // the sdk, "" while that isn't known, and WAITING_REMOVED for a device its
    // code let in and another device removed since, which only a new sign-in helps.
    // WAITING_RESTORE and WAITING_RESTORE_WORDS are a restore from an export that
    // has begun, which has a page of its own; the second needs the person now
    data class Waiting(val by: String, val signIn: SidecarSignInAct? = null) : SidecarHostState {
        val removed: Boolean get() = by == WAITING_REMOVED
        val restores: Boolean get() = by == WAITING_RESTORE || by == WAITING_RESTORE_WORDS
    }

    // the core's offline, with its reason (subprotocol_store_failed, or none)
    data class Offline(val reason: String) : SidecarHostState

    data object Online : SidecarHostState

    // a SidecarRevoke verified for this sidecar (the core's revoked, reason signed)
    data object Revoked : SidecarHostState

    // the host cannot run the sidecar for this network: a refusal's code, such
    // as an enrollment refused not_preview (AN-2), or a state it cannot read;
    // with the sdk's own message for a person where it wrote one, what tries
    // again where that can mend it, and the sign-in as for Unenrolled
    data class Unavailable(
        val code: String,
        val message: String = "",
        val retry: (() -> Unit)? = null,
        val signIn: SidecarSignInAct? = null,
    ) : SidecarHostState {
        val teamUnpaid: Boolean get() = code == UNAVAILABLE_TEAM_UNPAID
    }

    companion object {
        // the core's state names (the sdk's Sidecar.GetState)
        const val CORE_STATE_LOCKED = "locked"
        const val CORE_STATE_UNENROLLED = "unenrolled"
        const val CORE_STATE_OFFLINE = "offline"
        const val CORE_STATE_ONLINE = "online"
        const val CORE_STATE_REVOKED = "revoked"

        // the core's reasons (the sdk's Sidecar.GetStateReason)
        const val CORE_REASON_EXPIRED = "expired"
        const val CORE_REASON_REFUSED = "refused"
        const val CORE_REASON_PARENT_LOST = "parent_lost"
        const val CORE_REASON_SESSION_ENDED = "session_ended"
        const val CORE_REASON_KEYSTORE_LOST = "keystore_lost"
        const val CORE_REASON_SUBPROTOCOL_STORE_FAILED = "subprotocol_store_failed"

        // the code of a state name the app does not know
        const val UNAVAILABLE_UNKNOWN_STATE = "unknown_state"

        // api's code for an enrollment outside the preview networks (D-TRUST-3;
        // server's NetworkEnrollCodeNotPreview), drawn as "Not available for
        // this network yet" (AN-2)
        const val UNAVAILABLE_NOT_PREVIEW = "not_preview"

        // an enrollment refused without a code the app knows (AN-28)
        const val UNAVAILABLE_ENROLL_REFUSED = "enroll_refused"

        // this would be the first device of a Team whose plan nobody has bought
        // yet, so nothing was set up. The purchase mends it
        const val UNAVAILABLE_TEAM_UNPAID = "team_unpaid"

        // it isn't set up and the phone has no network: it goes on by itself
        // once there is one
        const val UNAVAILABLE_NO_CONNECTION = "no_connection"

        // the phone has a network, and the server didn't answer the set-up:
        // the sdk asks again by itself
        const val UNAVAILABLE_NO_ANSWER = "no_answer"

        // the keychain stays locked after the user unlocked: the key store
        // answered Failed, or something else stopped Unlock("")
        const val UNAVAILABLE_KEYSTORE_FAILED = "keystore_failed"

        // the sign-in doesn't say who it is of, so nobody's state opens; a
        // new sign-in mends it
        const val UNAVAILABLE_PERSON_UNKNOWN = "person_unknown"

        // what is set up here is another member's of the network: nothing of
        // it is shown, and the app can offer nothing that would mend it
        const val UNAVAILABLE_OTHER_SIGN_IN = "other_sign_in"

        // NewSidecarLocal refused
        const val UNAVAILABLE_OPEN_FAILED = "open_failed"

        const val WAITING_REMOVED = "removed"
        const val WAITING_RESTORE = "restore"
        const val WAITING_RESTORE_WORDS = "restore_words"
    }
}

/** Why Support has no Sidecar, "" while it has one or may soon, and whether the phone has no network at all. */
data class SidecarHelp(val reasonId: String = "", val offline: Boolean = false)

private val NoSidecarHelp: StateFlow<SidecarHelp> = MutableStateFlow(SidecarHelp())

private val NoSignedOutStorage: StateFlow<Boolean> = MutableStateFlow(false)

/**
 * The state the sdk's host names (sidecar_app_host.go's SidecarAppHost*). A
 * name the app does not know is unavailable, never one that lets a screen act.
 */
internal fun sidecarHostStateOf(
    stateId: String,
    reasonId: String,
    message: String,
    retry: (() -> Unit)? = null,
    signIn: SidecarSignInAct? = null,
): SidecarHostState = when (stateId) {
    "off" -> SidecarHostState.Off
    "not_signed_in" -> SidecarHostState.NotSignedIn
    "paused" -> SidecarHostState.Paused
    "starting" -> SidecarHostState.Starting
    SidecarHostState.CORE_STATE_LOCKED -> SidecarHostState.Locked(retry)
    SidecarHostState.CORE_STATE_UNENROLLED -> SidecarHostState.Unenrolled(reasonId, signIn)
    "set_up" -> SidecarHostState.SetUp(asked = reasonId == "asked")
    "waiting" -> SidecarHostState.Waiting(by = reasonId, signIn)
    SidecarHostState.CORE_STATE_OFFLINE -> SidecarHostState.Offline(reasonId)
    SidecarHostState.CORE_STATE_ONLINE -> SidecarHostState.Online
    SidecarHostState.CORE_STATE_REVOKED -> SidecarHostState.Revoked
    "unavailable" -> SidecarHostState.Unavailable(reasonId, message, retry, signIn)
    else -> SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_UNKNOWN_STATE)
}

/** What a person can do where only a new sign-in brings the sidecar back. The sdk says which (SidecarAppHostAct*). */
enum class SidecarSignInAct {
    // a guest, who could not come back after a sign-out: add a way to sign in to this account
    ADD_SIGN_IN,

    // sign out on this device and in again
    SIGN_IN_AGAIN,
}

internal fun sidecarSignInActOf(actId: String): SidecarSignInAct? = when (actId) {
    "add_sign_in" -> SidecarSignInAct.ADD_SIGN_IN
    "sign_in_again" -> SidecarSignInAct.SIGN_IN_AGAIN
    else -> null
}

/**
 * What the Developer screen shows of the host beside its state: the core's
 * own state and reason as it named them, this sidecar's id, and the last
 * refusal's message as the sdk wrote it. Empty where there is none.
 */
data class SidecarHostDetail(
    val coreState: String = "",
    val coreReason: String = "",
    val sidecarId: String = "",
    val message: String = "",
)
