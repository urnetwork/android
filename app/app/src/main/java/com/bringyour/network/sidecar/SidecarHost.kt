package com.bringyour.network.sidecar

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The app's sidecar host, as the tab and screen view models read it: the
 * sidecar role's state and its events, with no `com.bringyour.sdk` type in
 * them, so a JVM test drives any screen over a fake host.
 *
 * The app binds [SdkSidecarHost] (SidecarModule), which opens the sdk's
 * Sidecar while the gate is open, a network is signed in and the app is in
 * the foreground (owner decision 197), and hands the Sidecar itself to the
 * screens' sdk adapters through [SidecarSdkAccess], which no JVM test
 * touches. [UnavailableSidecarHost] is the host of a build that runs none.
 */
interface SidecarHost {
    val state: StateFlow<SidecarHostState>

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
    // background, where the sidecar role does not run (owner decision 197):
    // the host closed it, and opens it again at the next foreground
    data object Paused : SidecarHostState

    // the host is opening the Sidecar and has no state from the core yet
    data object Starting : SidecarHostState

    // the keychain is closed until the user unlocks the device (Direct Boot)
    data object Locked : SidecarHostState

    // the core's unenrolled, with its reason as the core names it: expired,
    // refused, parent_lost, session_ended or keystore_lost, or none before the
    // first enrollment
    data class Unenrolled(val reason: String) : SidecarHostState

    // the core's offline, with its reason (subprotocol_store_failed, or none)
    data class Offline(val reason: String) : SidecarHostState

    data object Online : SidecarHostState

    // a SidecarRevoke verified for this sidecar (the core's revoked, reason signed)
    data object Revoked : SidecarHostState

    // the host cannot run the sidecar for this network: a refusal's code, such
    // as an enrollment refused not_preview (AN-2), or a state it cannot read;
    // with the sdk's own message for a person where it wrote one
    data class Unavailable(val code: String, val message: String = "") : SidecarHostState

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

        // the keychain stays locked after the user unlocked: the key store
        // answered Failed, or something else stopped Unlock("")
        const val UNAVAILABLE_KEYSTORE_FAILED = "keystore_failed"

        // NewSidecarLocal refused, or the network id names no instance
        const val UNAVAILABLE_OPEN_FAILED = "open_failed"

        /**
         * The state the core reports (the sdk's GetState and GetStateReason).
         * A name the app does not know is Unavailable, never Online: a newer
         * core's state is not taken for one that lets the screens act.
         */
        fun fromCore(state: String, reason: String): SidecarHostState = when (state) {
            CORE_STATE_LOCKED -> Locked
            CORE_STATE_UNENROLLED -> Unenrolled(reason)
            CORE_STATE_OFFLINE -> Offline(reason)
            CORE_STATE_ONLINE -> Online
            CORE_STATE_REVOKED -> Revoked
            else -> Unavailable(UNAVAILABLE_UNKNOWN_STATE)
        }
    }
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
