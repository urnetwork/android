package com.bringyour.network.sidecar

import android.content.Context

/**
 * No platform authenticator on this flavor: its build has no presence signer,
 * and another device approves (§18.5; ANDROID-UI.md's L25 puts the signer on
 * the play flavor alone).
 */
@Suppress("UNUSED_PARAMETER")
fun sidecarPresenceAuthenticators(context: Context): SidecarPresenceAuthenticatorFactory =
    SidecarPresenceAuthenticatorFactory { null }
