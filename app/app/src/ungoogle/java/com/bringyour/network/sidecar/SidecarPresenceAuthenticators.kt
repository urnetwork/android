package com.bringyour.network.sidecar

import android.content.Context
import com.bringyour.sdk.SidecarPresenceKeyHost

/** No passkey on this flavor, which holds no Google Play services: its phone signs with a key of its own ([sidecarPresenceKeyHost]). */
@Suppress("UNUSED_PARAMETER")
fun sidecarPresenceAuthenticators(context: Context): SidecarPresenceAuthenticatorFactory =
    SidecarPresenceAuthenticatorFactory { null }

/** This flavor's presence key, in the phone's own key store (§16.6, owner decision 1154). */
internal fun sidecarPresenceKeyHost(context: Context): SidecarPresenceKeyHost? = phonePresenceKeyHost(context)
