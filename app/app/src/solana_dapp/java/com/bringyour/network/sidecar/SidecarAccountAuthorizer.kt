package com.bringyour.network.sidecar

import android.content.Context

/** This flavor has no Google Play services, so a service that only the phone's account picker signs in to is connected on another device. */
@Suppress("UNUSED_PARAMETER")
internal fun sidecarAccountAuthorizer(context: Context): AccountAuthorizer? = null
