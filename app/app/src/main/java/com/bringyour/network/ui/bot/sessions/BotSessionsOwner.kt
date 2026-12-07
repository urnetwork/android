package com.bringyour.network.ui.bot.sessions

import kotlinx.coroutines.flow.StateFlow

/** One borrow, with reference identity even when a later enrollment uses the same handles. */
internal class BotSessionsScope(
    val foregroundSidecar: Any,
    val networkId: String,
    val memberId: String,
    val enrollmentGeneration: Long,
    val harness: Any,
)

internal data class BotSessionsSelection(val agentId: String, val runId: String) {
    override fun toString(): String = "BotSessionsSelection"
}

internal data class BotSessionsOwnerState(
    val scope: BotSessionsScope,
    val selected: BotSessionsSelection? = null,
)

internal sealed interface BotSessionsReply {
    class Json(val value: String) : BotSessionsReply
    data object Refused : BotSessionsReply
}

/** Supplied by the foreground Bot owner when its already open local Harness can be borrowed. */
internal interface BotSessionsOwner {
    /** Publish null on loss of authority and a fresh scope for any replacement or re-enrollment. */
    val state: StateFlow<BotSessionsOwnerState?>

    /** A live, nonblocking check of the captured app binding, safe on main and on the worker. */
    fun isCurrent(scope: BotSessionsScope): Boolean

    /**
     * The worker's only read. Use the captured local Harness and require native proof that its
     * admission and vault belong to scope.memberId before scanning and before returning.
     * A wrapper that checks the app sign-in and calls the existing unbound Runs is insufficient.
     */
    fun searchVerified(scope: BotSessionsScope, queryJson: String): BotSessionsReply
}

/** Compose keys compare by value, while an owner borrow belongs to a specific object. */
internal class BotSessionsOwnerKey(private val owner: BotSessionsOwner) {
    override fun equals(other: Any?): Boolean = other is BotSessionsOwnerKey && owner === other.owner

    override fun hashCode(): Int = System.identityHashCode(owner)
}
