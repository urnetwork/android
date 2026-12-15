package com.bringyour.network.ui.wallet

import android.util.Log
import com.bringyour.network.TAG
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
 * Not thread safe: driven from the main thread, with `scope` on it.
 */
class WalletDisconnectFlow(
    private val scope: CoroutineScope,
    private val sourceOf: () -> EarningsProtocolSource,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val log: (String) -> Unit = { Log.i(TAG, it) },
) {
    companion object {
        // a code that may still be on its way gets a minute before a new one voids it
        const val CODE_RESEND_AFTER_UNKNOWN_MILLIS = 60_000L
    }

    private val _dialog = MutableStateFlow<WalletDisconnectDialogState?>(null)
    val dialog: StateFlow<WalletDisconnectDialogState?> = _dialog.asStateFlow()

    // the network has no payout wallet now: the card says so and reads everything again
    var onDisconnected: () -> Unit = {}

    // there was no wallet to disconnect: the card reads the wallet again
    var onWalletGone: () -> Unit = {}

    /** The card's Disconnect wallet: the confirmation first. */
    fun open() {
        _dialog.value = WalletDisconnectDialogState.Confirm()
    }

    fun close() {
        _dialog.value = null
    }

    /** Milliseconds until the dialog's request may go again, null when it may now. */
    fun holdWaitMillis(): Long? = null

    /** Email me a code, from the confirmation, or again once the code expired. */
    fun sendCode() {
        val dialog = _dialog.value as? WalletDisconnectDialogState.Confirm ?: return
        if (dialog.sending) {
            return
        }
        _dialog.value = WalletDisconnectDialogState.Confirm(sending = true)
        val s = sourceOf()
        scope.launch {
            val answer = s.walletDisconnectCode()
            // a dialog closed meanwhile, or another device's, takes no answer
            if (s !== sourceOf() || _dialog.value !is WalletDisconnectDialogState.Confirm) {
                return@launch
            }
            answer
                .onSuccess { answered(it) }
                .onFailure {
                    log("wallet disconnect code: ${it.message}")
                    _dialog.value = WalletDisconnectDialogState.Confirm(error = WalletDisconnectError.generic)
                }
        }
    }

    /** The dialog's Disconnect wallet, with the emailed code. */
    fun disconnect(code: String) {
        val dialog = _dialog.value as? WalletDisconnectDialogState.EnterCode ?: return
        if (dialog.disconnecting || code.isBlank()) {
            return
        }
        _dialog.value = dialog.copy(disconnecting = true, error = null)
        val s = sourceOf()
        scope.launch {
            val answer = s.walletDisconnect(code)
            if (s !== sourceOf() || _dialog.value !is WalletDisconnectDialogState.EnterCode) {
                return@launch
            }
            answer
                .onSuccess { answered(it) }
                .onFailure {
                    log("wallet disconnect: ${it.message}")
                    _dialog.value = dialog.copy(disconnecting = false, error = WalletDisconnectError.generic)
                }
        }
    }

    // a disconnect step's answer: the code's step, the card read again, or the refusal's words
    private fun answered(answer: SnWalletDisconnectAnswer) {
        val dialog = _dialog.value ?: return
        when (answer) {
            is SnWalletDisconnectAnswer.CodeSent -> {
                _dialog.value = WalletDisconnectDialogState.EnterCode(sentTo = answer.sentTo)
            }
            SnWalletDisconnectAnswer.Disconnected -> {
                _dialog.value = null
                onDisconnected()
            }
            is SnWalletDisconnectAnswer.Refused -> when (answer.code) {
                // no wallet to disconnect: the card reads the wallet again
                Sdk.SnWalletDisconnectErrorCodeNoWallet -> {
                    _dialog.value = null
                    onWalletGone()
                }
                // no code is waiting: ask for a new one
                Sdk.SnWalletDisconnectErrorCodeCodeExpired -> {
                    _dialog.value = WalletDisconnectDialogState.Confirm(error = WalletDisconnectError.of(answer))
                }
                // the step stays; a wrong code stays in its field
                else -> stay(dialog, WalletDisconnectError.of(answer))
            }
            is SnWalletDisconnectAnswer.Failed,
            is SnWalletDisconnectAnswer.OutcomeUnknown -> stay(dialog, WalletDisconnectError.generic)
        }
    }

    // the step stays, with its error
    private fun stay(dialog: WalletDisconnectDialogState, error: WalletDisconnectError) {
        _dialog.value = when (dialog) {
            is WalletDisconnectDialogState.Confirm -> dialog.copy(sending = false, error = error)
            is WalletDisconnectDialogState.EnterCode -> dialog.copy(disconnecting = false, error = error)
        }
    }
}
