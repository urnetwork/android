package com.bringyour.network.sidecar

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The app's sidecar host, as the tab and screen view models read it: the
 * sidecar role's state and its events, with no `com.bringyour.sdk` type in
 * them, so a JVM test drives any screen over a fake host.
 *
 * The shell binds [UnavailableSidecarHost], which is always [SidecarHostState.Off]
 * (SidecarModule). android-ui-host replaces it with the host that opens the
 * sdk's Sidecar while the gate is open, a network is signed in and the app is
 * in the foreground (owner decision 197), and hands the Sidecar itself to the
 * screens' sdk adapters through an accessor no JVM test touches.
 */
interface SidecarHost {
    val state: StateFlow<SidecarHostState>

    val events: SharedFlow<SidecarHostEvent>
}

/**
 * The sidecar role's state: the core's five (§18.5's State: locked,
 * unenrolled, offline, online, revoked, with their reasons) and the app's own
 * before the core runs.
 */
sealed interface SidecarHostState {
    // no sidecar here: the gate is closed, or this build has no host yet
    data object Off : SidecarHostState

    // the gate is open and no network is signed in
    data object NotSignedIn : SidecarHostState

    // the host is opening the Sidecar and has no state from the core yet
    data object Starting : SidecarHostState

    // the keychain is closed until the user unlocks the device (Direct Boot)
    data object Locked : SidecarHostState

    // the core's unenrolled, with its reason as the core names it: expired,
    // refused, parent_lost, session_ended or keystore_lost
    data class Unenrolled(val reason: String) : SidecarHostState

    // the core's offline, with its reason (subprotocol_store_failed, or none)
    data class Offline(val reason: String) : SidecarHostState

    data object Online : SidecarHostState

    // a SidecarRevoke verified for this sidecar (the core's revoked, reason signed)
    data object Revoked : SidecarHostState

    // the host cannot run the sidecar for this network: a refusal's code, such
    // as an enrollment refused not_preview (AN-2), or a state it cannot read
    data class Unavailable(val code: String) : SidecarHostState

    companion object {
        // the core's state names (the sdk's Sidecar.GetState)
        const val CORE_STATE_LOCKED = "locked"
        const val CORE_STATE_UNENROLLED = "unenrolled"
        const val CORE_STATE_OFFLINE = "offline"
        const val CORE_STATE_ONLINE = "online"
        const val CORE_STATE_REVOKED = "revoked"

        // the code of a state name the app does not know
        const val UNAVAILABLE_UNKNOWN_STATE = "unknown_state"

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
 * One of the core's events (§5.4's SidecarEvent): its kind as the core names
 * it (state, approval_pending, refused, mail_send, ...) and its fields as
 * text. android-ui-host fills it from the sdk's AddEventListener; the screens
 * that act on a kind read the fields they need.
 */
data class SidecarHostEvent(
    val kind: String,
    val fields: Map<String, String>,
)
