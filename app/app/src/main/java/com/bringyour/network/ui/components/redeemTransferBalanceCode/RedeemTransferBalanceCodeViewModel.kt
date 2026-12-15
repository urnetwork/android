package com.bringyour.network.ui.components.redeemTransferBalanceCode

import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.utils.formatBalanceBytes
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject

/**
 * Why a redeem failed. These must stay distinguishable: a transport failure can
 * arrive after the server already committed the redeem, so reporting it as "bad
 * code" tells the user their (consumed) code is invalid. The server's `result.error`
 * payload, by contrast, is an authoritative rejection.
 */
sealed class RedeemBalanceCodeFailure {
    /** No server answer (network failure, device/api not up). The redeem may have committed. */
    object Transport : RedeemBalanceCodeFailure()

    /** The server could not take the redeem now (the sdk's retry_shortly): nothing ran. */
    object Busy : RedeemBalanceCodeFailure()

    /** The redeem was never sent, for want of the network credential (not_sent): nothing ran. */
    object SignInAgain : RedeemBalanceCodeFailure()

    /**
     * The code is already redeemed by this network: a data code whose data is already
     * on the balance (the sdk's already_redeemed).
     */
    object AlreadyRedeemed : RedeemBalanceCodeFailure()

    /**
     * Another network redeemed the code (the sdk's redeemed_elsewhere): in practice a
     * gift someone else used. Nothing changed here; never the data line above.
     */
    object RedeemedElsewhere : RedeemBalanceCodeFailure()

    /** Server answered: unknown/invalid code (or a data code another network redeemed). */
    object Invalid : RedeemBalanceCodeFailure()

    /**
     * Server answered: a year from a discounted gift pack, redeemed on the
     * account that bought the pack (owner 2026-11-30: "No self-redeem of
     * discounted gifts"). Nothing was used up: the code can go to someone else.
     */
    object OwnGift : RedeemBalanceCodeFailure()

    /**
     * Server answered: a year from a discounted gift pack, redeemed on an
     * account that already got the welcome offer. Nothing was used up: the
     * code can go to someone else.
     */
    object WelcomeOffer : RedeemBalanceCodeFailure()
}

/**
 * The year of Pro a gift code granted (the sdk classification's `pro`). It starts
 * at the redeem, or, when `queued`, after the network's current paid Pro period.
 * A time the answer leaves out is null. A gift the network already held, found on
 * its redeemed list after a lost answer, has the year the list gives (queued too).
 */
data class RedeemedProGrant(
    val startTimeMillis: Long?,
    val endTimeMillis: Long?,
    val queued: Boolean,
)

/**
 * A credited redeem: what the code added to this network, from the server's answer.
 *
 * There are two kinds of code (GIFTOFPRIVACY.md section 5). A data code adds data
 * (transfer_balance.balance_byte_count) and no Pro. A Pro gift code adds a year of
 * Pro (`pro`); its answer still carries a transfer balance, with 0 bytes. So `pro`,
 * not the byte count, tells the two apart: it is null for a data code, and for any
 * code on an older server, which never answers with it.
 */
data class RedeemedBalanceCode(
    val addedByteCount: Long,
    val pro: RedeemedProGrant? = null,
)

/**
 * A Pro period's date in the device's locale and time zone ("Nov 13, 2027"), the
 * form the crypto term notice gives its renew-by date.
 */
internal fun formatProDate(millis: Long): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))

/**
 * The confirmation for a credited redeem.
 *
 * - A gift code: "A year of Pro is yours." When the year is queued after a paid
 *   period, the day it starts instead. A queued answer without a start time falls
 *   back to the plain message, which is still true.
 * - A data code: "Balance code redeemed." and the data it added. An answer without
 *   a byte count (an older server) confirms the redeem alone.
 */
internal fun balanceCodeRedeemedMessage(
    redeemed: RedeemedBalanceCode,
    redeemedText: String,
    dataAddedText: (amount: String) -> String,
    proRedeemedText: String,
    proQueuedText: (startDate: String) -> String,
    formatBytes: (Long) -> String = formatBalanceBytes,
    formatDate: (Long) -> String = ::formatProDate,
): String {
    val pro = redeemed.pro
    if (pro != null) {
        val startTimeMillis = pro.startTimeMillis
        return if (pro.queued && startTimeMillis != null) {
            proQueuedText(formatDate(startTimeMillis))
        } else {
            proRedeemedText
        }
    }
    return if (0L < redeemed.addedByteCount) {
        "$redeemedText ${dataAddedText(formatBytes(redeemed.addedByteCount))}"
    } else {
        redeemedText
    }
}

/**
 * The UI result for an SDK BalanceCodeRedeemOutcome* value; null is success.
 * `unknown` (the call failed and the redeemed-code list does not show the code)
 * stays a transport failure: the redeem may still have committed. Unless the
 * call's kind (the classification's errorKind, sdk B-6) says nothing ran: a
 * busy server, or a call never sent, which say so. A discounted
 * gift pack's year that the server refused (`own_gift`, `welcome_offer`) gets
 * its own words, never the invalid code's: the code is good, for someone else.
 */
internal fun redeemFailureForOutcome(outcome: String, errorKind: String = ""): RedeemBalanceCodeFailure? =
    when (outcome) {
        Sdk.BalanceCodeRedeemOutcomeRedeemed -> null
        Sdk.BalanceCodeRedeemOutcomeAlreadyRedeemed -> RedeemBalanceCodeFailure.AlreadyRedeemed
        Sdk.BalanceCodeRedeemOutcomeRedeemedElsewhere -> RedeemBalanceCodeFailure.RedeemedElsewhere
        Sdk.BalanceCodeRedeemOutcomeInvalid -> RedeemBalanceCodeFailure.Invalid
        Sdk.BalanceCodeRedeemOutcomeOwnGift -> RedeemBalanceCodeFailure.OwnGift
        Sdk.BalanceCodeRedeemOutcomeWelcomeOffer -> RedeemBalanceCodeFailure.WelcomeOffer
        else -> when (errorKind) {
            Sdk.ApiErrorKindRetryShortly -> RedeemBalanceCodeFailure.Busy
            Sdk.ApiErrorKindNotSent -> RedeemBalanceCodeFailure.SignInAgain
            else -> RedeemBalanceCodeFailure.Transport
        }
    }

/**
 * The credited code for the sdk's classification of a redeem
 * (Api.redeemBalanceCodeAndClassify): the data it added, or a gift's year of Pro.
 * Null for every outcome but redeemed, which redeemFailureForOutcome words, and
 * for no classification at all (no answer).
 */
internal fun redeemedBalanceCodeFor(outcome: String?, addedByteCount: Long, pro: RedeemedProGrant?): RedeemedBalanceCode? =
    if (outcome == Sdk.BalanceCodeRedeemOutcomeRedeemed) RedeemedBalanceCode(addedByteCount, pro) else null

/**
 * Whether a typed code can be redeemed: the SDK's format rule
 * (Sdk.isBalanceCodeFormatValid, its 26 characters as the server reads a typed
 * code), so a code typed as the card prints it, in groups of four with spaces,
 * enables Redeem. The redeem sends the code as typed: the server tries it as
 * given, then normalized.
 */
internal fun isTypedBalanceCodeValid(
    typed: String,
    isFormatValid: (String) -> Boolean = Sdk::isBalanceCodeFormatValid,
): Boolean = isFormatValid(typed)

@HiltViewModel
class RedeemTransferBalanceCodeViewModel @Inject constructor(
    deviceManager: DeviceManager
): ViewModel() {

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _code = MutableStateFlow(TextFieldValue(""))
    val code: TextFieldValue get() = _code.value

    val onTextChanged: (newCode: TextFieldValue) -> Unit = {
        _code.value = it
        // the SDK owns the code format (its length, as the server reads a typed
        // code), shared with every app, so the card's grouping enables Redeem
        _codeIsValid.value = isTypedBalanceCodeValid(it.text)
    }

    private val _codeIsValid = MutableStateFlow(false)
    val codeIsValid: StateFlow<Boolean> = _codeIsValid.asStateFlow()

    val redeem: (
            onSuccess: (RedeemedBalanceCode) -> Unit,
            onError: (RedeemBalanceCodeFailure) -> Unit
            ) -> Unit = { onSuccess, onError ->

        if (!_isLoading.value && _codeIsValid.value) {

            _isLoading.value = true

            val api = deviceManager.device?.api
            if (api != null) {
                // what the redeem did is the sdk's: it sends the code as typed, reads
                // the network's redeemed-code list when the redeem did not credit, and
                // classifies (owner 2026-12-08: "Fix now, through the SDK")
                api.redeemBalanceCodeAndClassify(code.text.trim()) { classification, _ ->
                    // the sdk answers once, always with a classification; none is no answer
                    val outcome = classification?.outcome ?: Sdk.BalanceCodeRedeemOutcomeUnknown
                    val redeemed = redeemedBalanceCodeFor(
                        outcome,
                        classification?.addedByteCount ?: 0L,
                        classification?.pro?.let { pro ->
                            RedeemedProGrant(
                                startTimeMillis = pro.startTime?.unixMilli()?.takeIf { 0L < it },
                                endTimeMillis = pro.endTime?.unixMilli()?.takeIf { 0L < it },
                                queued = pro.queued,
                            )
                        },
                    )
                    // the call's own kind says when nothing ran (busy, never sent)
                    val errorKind = classification?.errorKind.orEmpty()
                    val failure = redeemFailureForOutcome(outcome, errorKind) ?: RedeemBalanceCodeFailure.Transport
                    viewModelScope.launch {
                        _isLoading.value = false
                        if (redeemed != null) onSuccess(redeemed) else onError(failure)
                    }
                }
            } else {
                _isLoading.value = false
                onError(RedeemBalanceCodeFailure.Transport)
            }

        }

    }

}
