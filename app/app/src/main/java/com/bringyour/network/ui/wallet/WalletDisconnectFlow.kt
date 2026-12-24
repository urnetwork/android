package com.bringyour.network.ui.wallet

import android.util.Log
import com.bringyour.network.TAG
import com.bringyour.network.ui.shared.models.ApiFailure
import com.bringyour.network.ui.shared.models.apiFailureHoldMillis
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The payout wallet's disconnect dialog (WalletDisconnect.kt) on the Earnings
 * screen: the confirmation, which asks the server to email a code to the
 * account's sign-in addresses, then the code, which disconnects the wallet.
 * `sourceOf` is the device's protocol source now: an answer from another
 * device's, or for a dialog closed meanwhile, is dropped. A failure's words
 * go to `log` only.
 *
 * Both steps are keyed, and an outcome may be unknown (android audit AND-6,
 * AND-8; owner 2026-12-14):
 * - The disconnect goes through the sdk's re-check
 *   (snWalletDisconnectAndRecheck), which reads the wallet when its outcome
 *   is unknown: a wallet gone is a disconnect, never "code expired". When
 *   the read can't tell, the code step stays with its code, which still
 *   works if it wasn't used, and says it couldn't confirm. A code_expired
 *   answer after such a disconnect reads the wallet first: the first copy
 *   used the code up in the disconnect it made.
 * - A code request whose outcome is unknown may still be sending: the server
 *   holds it up to 3 minutes, and a second code voids the first. So the code
 *   step opens with no addresses and says a code may arrive, and a new code
 *   can be asked for only after [CODE_RESEND_AFTER_UNKNOWN_MILLIS].
 * - A busy server holds the next request; without the network credential
 *   nothing is sent and the dialog says to sign in again (AND-13).
 *
 * Not thread safe: driven from the main thread, with `scope` on it. Times
 * come from `nowMillis` so tests inject the clock.
 */
class WalletDisconnectFlow(
    private val scope: CoroutineScope,
    private val sourceOf: () -> EarningsProtocolSource,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val log: (String) -> Unit = { Log.i(TAG, walletLogText(it)) },
) {
    companion object {
        // a code that may still be on its way gets a minute before a new one voids it
        const val CODE_RESEND_AFTER_UNKNOWN_MILLIS = 60_000L
    }

    // the dialog's step; it runs on while hidden, so a late answer still applies
    private var state: WalletDisconnectDialogState? = null

    // the dialog was closed while its request ran: its answer applies, and the
    // next open shows where it left the dialog (owner decision 8)
    private var hidden = false

    private val _dialog = MutableStateFlow<WalletDisconnectDialogState?>(null)

    /** The dialog as it shows, null while closed. */
    val dialog: StateFlow<WalletDisconnectDialogState?> = _dialog.asStateFlow()

    private fun setState(next: WalletDisconnectDialogState?) {
        state = next
        if (next == null) {
            hidden = false
        }
        _dialog.value = if (hidden) null else next
    }

    // the network has no payout wallet now: the card says so and reads everything again
    var onDisconnected: () -> Unit = {}

    // there was no wallet to disconnect: the card reads the wallet again
    var onWalletGone: () -> Unit = {}

    // a disconnect's outcome was unknown: its code may have been used up by it
    private var disconnectWasUnknown = false

    // the next request waits until then: a first copy may still run, or the server is busy
    private var holdUntilMillis: Long? = null

    /**
     * The card's Disconnect wallet: the confirmation first, or the step a
     * request that ran on after the dialog closed left it at.
     */
    fun open() {
        if (hidden && state != null) {
            hidden = false
            _dialog.value = state
            return
        }
        disconnectWasUnknown = false
        setState(WalletDisconnectDialogState.Confirm())
    }

    /**
     * Cancel, or a tap outside. A request that runs goes on: leaving doesn't
     * cancel it, and its answer still applies (owner decision 8): a
     * disconnect reads the card again, and a sent code waits for the next
     * open.
     */
    fun close() {
        val current = state
        val running = (current as? WalletDisconnectDialogState.Confirm)?.sending == true ||
            (current as? WalletDisconnectDialogState.EnterCode)?.let { it.sending || it.disconnecting } == true
        if (running) {
            hidden = true
            _dialog.value = null
        } else {
            setState(null)
        }
    }

    /** Another device, or none: nothing of the last one's dialog stays. */
    fun reset() {
        hidden = false
        disconnectWasUnknown = false
        setState(null)
    }

    /** Milliseconds until the dialog's request may go again, null when it may now. */
    fun holdWaitMillis(): Long? = holdUntilMillis?.let { it - nowMillis() }?.takeIf { 0 < it }

    /**
     * Email me a code: from the confirmation, again once the code expired, or
     * from a code step whose code may not come, once its wait passed.
     */
    fun sendCode() {
        val dialog = state ?: return
        val asking = when (dialog) {
            is WalletDisconnectDialogState.Confirm -> if (dialog.sending) null else dialog.copy(sending = true, error = null)
            is WalletDisconnectDialogState.EnterCode -> {
                val resendAt = dialog.resendAtMillis
                if (!dialog.codeUnconfirmed || dialog.sending || dialog.disconnecting || (resendAt != null && nowMillis() < resendAt)) {
                    null
                } else {
                    dialog.copy(sending = true, error = null)
                }
            }
        } ?: return
        if (holdWaitMillis() != null) {
            return
        }
        val s = sourceOf()
        // the route needs the network credential, which the sdk sends: without it, nothing is
        if (!s.hasNetworkCredential()) {
            stay(dialog, WalletDisconnectError.signInAgain)
            return
        }
        setState(asking)
        scope.launch {
            val answer = s.walletDisconnectCode()
            // a dialog closed meanwhile, or another device's, takes no answer
            if (s !== sourceOf() || state != asking) {
                return@launch
            }
            answer
                .onSuccess { codeAnswered(it) }
                .onFailure {
                    log("wallet disconnect code: ${it.message}")
                    stay(asking, WalletDisconnectError.generic)
                }
        }
    }

    /** The dialog's Disconnect wallet, with the emailed code. */
    fun disconnect(code: String) {
        val dialog = state as? WalletDisconnectDialogState.EnterCode ?: return
        if (dialog.disconnecting || dialog.sending || code.isBlank() || holdWaitMillis() != null) {
            return
        }
        val s = sourceOf()
        if (!s.hasNetworkCredential()) {
            stay(dialog, WalletDisconnectError.signInAgain)
            return
        }
        val disconnecting = dialog.copy(disconnecting = true, error = null)
        setState(disconnecting)
        scope.launch {
            val answer = s.walletDisconnect(code)
            if (s !== sourceOf() || state != disconnecting) {
                return@launch
            }
            answer
                .onSuccess { disconnectAnswered(s, disconnecting, it) }
                .onFailure {
                    log("wallet disconnect: ${it.message}")
                    stay(disconnecting, WalletDisconnectError.generic)
                }
        }
    }

    // the code request's answer
    private fun codeAnswered(answer: SnWalletDisconnectAnswer) {
        val dialog = state ?: return
        when (answer) {
            is SnWalletDisconnectAnswer.OutcomeUnknown -> {
                hold(answer.errorKind, answer.retryAfterMillis)
                // a code may be on its way: enter it if it comes, or ask again later
                setState(WalletDisconnectDialogState.EnterCode(
                    sentTo = emptyList(),
                    codeUnconfirmed = true,
                    resendAtMillis = nowMillis() + CODE_RESEND_AFTER_UNKNOWN_MILLIS,
                ))
            }
            else -> answered(dialog, answer)
        }
    }

    // the disconnect's answer
    private suspend fun disconnectAnswered(
        s: EarningsProtocolSource,
        dialog: WalletDisconnectDialogState.EnterCode,
        answer: SnWalletDisconnectAnswer,
    ) {
        when {
            answer is SnWalletDisconnectAnswer.OutcomeUnknown -> {
                hold(answer.errorKind, answer.retryAfterMillis)
                disconnectWasUnknown = true
                // the step stays, with its code, which still works if it wasn't used
                stay(dialog, WalletDisconnectError.outcomeUnknown)
            }
            answer is SnWalletDisconnectAnswer.Refused &&
                answer.code == Sdk.SnWalletDisconnectErrorCodeCodeExpired &&
                disconnectWasUnknown -> {
                // the first copy may have used the code up in its disconnect: read the wallet first
                s.fetchWallet()
                if (s !== sourceOf() || state != dialog) {
                    return
                }
                val read = s.walletDisconnectRead()
                when {
                    read != null && !read.disconnectable -> answered(dialog, SnWalletDisconnectAnswer.Disconnected)
                    read == null -> setState(WalletDisconnectDialogState.Confirm(error = WalletDisconnectError.outcomeUnknown))
                    else -> answered(dialog, answer)
                }
            }
            else -> answered(dialog, answer)
        }
    }

    // an answer that decided the step: the code's step, the card read again, or the refusal's words
    private fun answered(dialog: WalletDisconnectDialogState, answer: SnWalletDisconnectAnswer) {
        when (answer) {
            is SnWalletDisconnectAnswer.CodeSent -> {
                setState(WalletDisconnectDialogState.EnterCode(sentTo = answer.sentTo))
            }
            SnWalletDisconnectAnswer.Disconnected -> {
                disconnectWasUnknown = false
                setState(null)
                onDisconnected()
            }
            is SnWalletDisconnectAnswer.Refused -> when (answer.code) {
                // no wallet to disconnect: the card reads the wallet again
                Sdk.SnWalletDisconnectErrorCodeNoWallet -> {
                    disconnectWasUnknown = false
                    setState(null)
                    onWalletGone()
                }
                // no code is waiting: ask for a new one
                Sdk.SnWalletDisconnectErrorCodeCodeExpired -> {
                    disconnectWasUnknown = false
                    setState(WalletDisconnectDialogState.Confirm(error = WalletDisconnectError.of(answer)))
                }
                // the step stays; a wrong code stays in its field
                else -> stay(dialog, WalletDisconnectError.of(answer))
            }
            is SnWalletDisconnectAnswer.Failed -> {
                hold(answer.errorKind, answer.retryAfterMillis)
                stay(dialog, failedError(answer.errorKind))
            }
            // the code request's and the disconnect's own handling come first
            is SnWalletDisconnectAnswer.OutcomeUnknown -> stay(dialog, WalletDisconnectError.outcomeUnknown)
        }
    }

    // a call whose failure changed nothing
    private fun failedError(errorKind: String): WalletDisconnectError = when (errorKind) {
        Sdk.ApiErrorKindNotSent -> WalletDisconnectError.signInAgain
        Sdk.ApiErrorKindRetryShortly -> WalletDisconnectError.busy
        else -> WalletDisconnectError.generic
    }

    private fun hold(errorKind: String, retryAfterMillis: Long) {
        holdUntilMillis = apiFailureHoldMillis(ApiFailure.ofKind(errorKind, retryAfterMillis))
            .takeIf { 0 < it }?.let { nowMillis() + it }
    }

    // the step stays, with its error
    private fun stay(dialog: WalletDisconnectDialogState, error: WalletDisconnectError) {
        setState(when (dialog) {
            is WalletDisconnectDialogState.Confirm -> dialog.copy(sending = false, error = error)
            is WalletDisconnectDialogState.EnterCode -> dialog.copy(disconnecting = false, sending = false, error = error)
        })
    }
}
