package com.bringyour.network.sidecar

import com.bringyour.sdk.Api
import com.bringyour.sdk.Sidecar
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * The sdk's Sidecar the host holds open, for the screens' sdk adapters (the
 * `<Screen>ViewModel`'s inner controller, ANDROID-UI.md 1.4) and nothing
 * else: a screen model and its JVM test read [SidecarHost]'s state, never
 * this, since the gomobile classes load libgojni as they initialize.
 *
 * The Sidecar is the host's: an adapter binds a surface of it (GetMail,
 * Support(), Team(), ...) while it is the one [sidecar] holds, lets go when
 * it changes, and never closes it. It changes at each open and close: a
 * background, a sign-out, another network, the gate.
 */
interface SidecarSdkAccess {
    // the open Sidecar of the signed-in network, or null while none is open
    val sidecar: StateFlow<Sidecar?>

    /** Changes to the app's network sign-in, independently of when the Sidecar closes. */
    val teamSignInChanges: Flow<Unit>

    /** The network API and sign-in that opened this exact app Sidecar. */
    fun teamSignIn(sidecar: Sidecar): SidecarSignInBinding<Api>?
}
