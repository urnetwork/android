package com.bringyour.network.sidecar

import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** The app's authenticated device and its sign-in generation. */
internal class SidecarSignIns<D : Any> {
    private class SignIn<D : Any>(val device: D) {
        // A chooser may outlive a sign-out, even on the same device. No account
        // identifier goes in the pending intent, and a process restart invalidates it.
        val fillGeneration = UUID.randomUUID().toString()
    }

    private val live = MutableStateFlow<SignIn<D>?>(null)
    val changes: Flow<Unit> = live.map { Unit }

    fun set(device: D?) {
        live.value = device?.let { SignIn(it) }
    }

    fun end(device: D) {
        live.update { signIn -> signIn?.takeUnless { it.device === device } }
    }

    fun <A : Any> bind(device: D, stillOpen: () -> Boolean, api: (D) -> A?): SidecarSignInBinding<A>? {
        val signIn = live.value?.takeIf { it.device === device } ?: return null
        return SidecarSignInBinding(
            fillGeneration = signIn.fillGeneration,
            isCurrent = { live.value === signIn && stillOpen() },
            readApi = { api(signIn.device) },
        )
    }
}

class SidecarSignInBinding<A : Any> internal constructor(
    internal val fillGeneration: String,
    private val isCurrent: () -> Boolean,
    private val readApi: () -> A?,
) {
    internal val current: Boolean get() = isCurrent()

    internal fun acceptsFill(generation: String?): Boolean = generation == fillGeneration && current

    internal fun api(): A? = if (current) readApi()?.takeIf { current } else null
}
