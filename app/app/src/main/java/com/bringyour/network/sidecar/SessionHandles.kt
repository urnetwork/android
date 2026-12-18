package com.bringyour.network.sidecar

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map

/**
 * Read the current handle and observe replacements from the same session.
 * Gomobile considers every Sidecar equal. Keep only the host's sessions in
 * StateFlow so a collector that misses a brief close still sees the new open.
 */
class SessionHandles<out Handle : Any> internal constructor(
    changes: Flow<Handle?>,
    private val current: () -> Handle?,
) : Flow<Handle?> by changes {
    val value: Handle? get() = current()
}

internal fun <Session : Any, Handle : Any> StateFlow<Session?>.sessionHandles(
    handle: (Session) -> Handle,
): SessionHandles<Handle> = SessionHandles(
    changes = map { it?.let(handle) },
    current = { value?.let(handle) },
)
