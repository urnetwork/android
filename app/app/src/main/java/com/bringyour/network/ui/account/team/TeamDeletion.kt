package com.bringyour.network.ui.account.team

import androidx.compose.runtime.getValue
import com.bringyour.network.ui.wallet.PayoutKeyDeletion
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The sign-in object changes on every new session, including a second login as the same person. */
internal class TeamDeleteTarget(
    private val signIn: Any,
    val networkId: String,
    val networkName: String,
    val memberId: String,
) {
    fun sameOwner(other: TeamDeleteTarget?): Boolean =
        other != null && signIn === other.signIn && networkId == other.networkId &&
            networkName == other.networkName && memberId == other.memberId

    fun confirms(typed: String): Boolean = networkName.isNotBlank() && typed == networkName &&
        isTeamMemberId(networkId) && isTeamMemberId(memberId)
}

/** Each opening is a distinct, one-use confirmation, even if the same Team is still active. */
internal class TeamDeletePrompt(val target: TeamDeleteTarget)

internal class TeamDeleteFailure(val message: String?)

/**
 * Access comes from the resumed Team page. Recheck the signed role at both taps.
 * A refused or ambiguous result retires the prompt and requests a new access check.
 */
internal class TeamDeletion(
    private val current: () -> Boolean,
    private val recheck: (() -> Unit) -> Unit,
    private val send: (TeamDeleteTarget, PayoutKeyDeletion?, (TeamDeleteFailure?) -> Unit) -> Unit,
) {
    private var owner by mutableStateOf<TeamDeleteTarget?>(null)
    private var opening by mutableStateOf<TeamDeletePrompt?>(null)
    private var pending by mutableStateOf<TeamDeletePrompt?>(null)
    private var sent by mutableStateOf<TeamDeletePrompt?>(null)
    private var failedTarget: TeamDeleteTarget? = null

    var failure by mutableStateOf<TeamDeleteFailure?>(null)
        private set

    val available: Boolean get() = current() && owner != null && sent == null
    val prompt: TeamDeletePrompt? get() = opening?.takeIf { current() && it.target.sameOwner(owner) }
    val checking: Boolean get() = pending != null

    fun observe(target: TeamDeleteTarget?) {
        val valid = target?.takeIf { current() && it.confirms(it.networkName) }
        if (valid?.sameOwner(owner) == true) return
        cancel()
        if (valid?.sameOwner(failedTarget) != true) {
            failure = null
            failedTarget = null
        }
        owner = valid
    }

    fun open() {
        val target = owner ?: return
        if (!available || opening != null || checking) return
        val request = TeamDeletePrompt(target)
        pending = request
        failure = null
        recheck {
            if (pending === request) {
                pending = null
                if (available && target.sameOwner(owner)) opening = request
            }
        }
    }

    fun cancel() {
        opening = null
        pending = null
    }

    fun confirm(request: TeamDeletePrompt, typed: String, keyReview: PayoutKeyDeletion? = null) {
        if (request !== prompt || checking || !available || !request.target.confirms(typed)) return
        pending = request
        recheck {
            if (pending === request) {
                pending = null
                if (request === prompt && available) {
                    opening = null
                    sent = request
                    send(request.target, keyReview) { result -> complete(request, result) }
                }
            }
        }
    }

    private fun complete(request: TeamDeletePrompt, result: TeamDeleteFailure?) {
        if (sent !== request) return
        sent = null
        if (!current() || !request.target.sameOwner(owner)) return
        owner = null
        if (result != null) {
            failedTarget = request.target
            failure = result
            recheck {}
        }
    }
}
