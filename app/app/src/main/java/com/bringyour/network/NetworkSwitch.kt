package com.bringyour.network

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * A switch to another of the person's networks, from the sign-out of this one
 * until the sign-in screen has seen what became of it. The sign-in it goes with
 * is a secret, held in memory alone.
 */
internal class NetworkSwitch(val byJwt: String, val request: LoginRequest) {
    /** Null while the new sign-in is on its way. */
    val completion = MutableStateFlow<LoginClientCompletion?>(null)
}
