package com.bringyour.network.ui.wallet

import com.bringyour.network.R
import com.bringyour.sdk.BittensorConvertSnapshot
import com.bringyour.sdk.Sdk

/*
 * Convert SN25α to TAO as the sdk last said it (sdk BittensorConvertSnapshot,
 * apple/BTEASY.md, Convert), and the words for its text ids. The sdk decides
 * which amounts are possible, what to expect, and what to tell the user, and
 * it sends once per confirm; the screen draws it and passes the amount as it
 * is typed.
 */

/** The snapshot as plain values, for the screen. Amounts come with their unit, "" while not known. */
data class BittensorConvertUi(
    val version: Long = 0,
    // a Sdk.BittensorConvertScreen*
    val screen: String = Sdk.BittensorConvertScreenLoading,
    val titleId: String = "bittensor_convert_title",
    val bodyId: String = "bittensor_convert_body",
    // what the field holds, and the count that moves only when the sdk set it
    val amountText: String = "",
    val amountGeneration: Long = 0,
    val canEdit: Boolean = false,
    val canUseMax: Boolean = false,
    val balanceText: String = "",
    val taoBalanceText: String = "",
    val maxText: String = "",
    val priceText: String = "",
    val receiveText: String = "",
    val minimumText: String = "",
    val feeText: String = "",
    val estimating: Boolean = false,
    // text ids, "" for none
    val feeNoteId: String = "",
    val remainderNoteId: String = "",
    val remainderText: String = "",
    val errorId: String = "",
    val errorText: String = "",
    // the one primary button, a Sdk.BittensorConvertAction*
    val action: String = Sdk.BittensorConvertActionConfirm,
    val actionLabelId: String = "bittensor_convert_confirm",
    val actionEnabled: Boolean = false,
    val busy: Boolean = false,
    val soldText: String = "",
    val receivedText: String = "",
    val fundsDisclaimer: String = "",
)

/** Copies the sdk's snapshot. Off the main thread: every field is a call into the sdk. */
internal fun bittensorConvertUi(snapshot: BittensorConvertSnapshot): BittensorConvertUi = BittensorConvertUi(
    version = snapshot.version,
    screen = snapshot.screen.orEmpty(),
    titleId = snapshot.titleId.orEmpty(),
    bodyId = snapshot.bodyId.orEmpty(),
    amountText = snapshot.amountText.orEmpty(),
    amountGeneration = snapshot.amountGeneration,
    canEdit = snapshot.canEdit,
    canUseMax = snapshot.canUseMax,
    balanceText = snapshot.balanceText.orEmpty(),
    taoBalanceText = snapshot.taoBalanceText.orEmpty(),
    maxText = snapshot.maxText.orEmpty(),
    priceText = snapshot.priceText.orEmpty(),
    receiveText = snapshot.receiveText.orEmpty(),
    minimumText = snapshot.minimumText.orEmpty(),
    feeText = snapshot.feeText.orEmpty(),
    estimating = snapshot.estimating,
    feeNoteId = snapshot.feeNoteId.orEmpty(),
    remainderNoteId = snapshot.remainderNoteId.orEmpty(),
    remainderText = snapshot.remainderText.orEmpty(),
    errorId = snapshot.errorId.orEmpty(),
    errorText = snapshot.errorText.orEmpty(),
    action = snapshot.action.orEmpty(),
    actionLabelId = snapshot.actionLabelId.orEmpty(),
    actionEnabled = snapshot.actionEnabled,
    busy = snapshot.busy,
    soldText = snapshot.soldText.orEmpty(),
    receivedText = snapshot.receivedText.orEmpty(),
    fundsDisclaimer = snapshot.fundsDisclaimer.orEmpty(),
)

/**
 * The words for one of the snapshot's text ids, with what [convert] says they
 * take; null for "" and for an id this app has no words for.
 */
internal fun bittensorConvertWords(id: String, convert: BittensorConvertUi): SnapshotWords? = when (id) {
    "bittensor_convert_title" -> SnapshotWords.Line(R.string.bittensor_convert_title)
    "bittensor_convert_body" -> SnapshotWords.Line(R.string.bittensor_convert_body)
    "bittensor_convert_confirm" -> SnapshotWords.Line(R.string.bittensor_convert_confirm)
    "bittensor_convert_sending_title" -> SnapshotWords.Line(R.string.bittensor_convert_sending_title)
    "bittensor_convert_sending_body" -> SnapshotWords.Line(R.string.bittensor_convert_sending_body)
    "bittensor_convert_waiting_title" -> SnapshotWords.Line(R.string.bittensor_convert_waiting_title)
    "bittensor_convert_waiting_body" -> SnapshotWords.Line(R.string.bittensor_convert_waiting_body)
    "bittensor_convert_done_title" -> SnapshotWords.Line(R.string.bittensor_convert_done_title)
    "bittensor_convert_done_body" -> SnapshotWords.Line(R.string.bittensor_convert_done_body, listOf(convert.soldText, convert.receivedText))
    "bittensor_convert_failed_title" -> SnapshotWords.Line(R.string.bittensor_convert_failed_title)
    "bittensor_convert_unknown_title" -> SnapshotWords.Line(R.string.bittensor_convert_unknown_title)
    "bittensor_convert_unknown_body" -> SnapshotWords.Line(R.string.bittensor_convert_unknown_body)
    "bittensor_convert_fee_in_alpha" -> SnapshotWords.Line(R.string.bittensor_convert_fee_in_alpha, listOf(convert.feeText))
    "bittensor_convert_remainder" -> SnapshotWords.Line(R.string.bittensor_convert_remainder, listOf(convert.remainderText))
    "bittensor_convert_error_update" -> SnapshotWords.Line(R.string.bittensor_convert_error_update)
    "bittensor_convert_error_nothing" -> SnapshotWords.Line(R.string.bittensor_convert_error_nothing)
    "bittensor_convert_error_too_little" -> SnapshotWords.Line(R.string.bittensor_convert_error_too_little)
    "bittensor_convert_error_amount_low" -> SnapshotWords.Line(R.string.bittensor_convert_error_amount_low, listOf(convert.errorText))
    "bittensor_convert_error_amount_high" -> SnapshotWords.Line(R.string.bittensor_convert_error_amount_high, listOf(convert.errorText))
    "bittensor_convert_error_amount" -> SnapshotWords.Line(R.string.bittensor_convert_error_amount)
    "bittensor_convert_error_impact" -> SnapshotWords.Line(R.string.bittensor_convert_error_impact)
    "bittensor_convert_error_price" -> SnapshotWords.Line(R.string.bittensor_convert_error_price)
    "bittensor_convert_error_pending" -> SnapshotWords.Line(R.string.bittensor_convert_error_pending)
    "bittensor_convert_error_refused" -> SnapshotWords.Line(R.string.bittensor_convert_error_refused)
    "bittensor_convert_error_expired" -> SnapshotWords.Line(R.string.bittensor_convert_error_expired)
    "bittensor_convert_error_failed" -> SnapshotWords.Line(R.string.bittensor_convert_error_failed)
    "bittensor_convert_error_chain" -> SnapshotWords.Line(R.string.bittensor_convert_error_chain)
    "bittensor_key_no_longer_here" -> SnapshotWords.Line(R.string.bittensor_key_no_longer_here)
    "bittensor_key_deleted_body" -> SnapshotWords.Line(R.string.bittensor_key_deleted_body)
    "bittensor_key_failure_keychain" -> SnapshotWords.Line(R.string.bittensor_key_failure_keychain)
    "continue_txt" -> SnapshotWords.Line(R.string.continue_txt)
    "try_again" -> SnapshotWords.Line(R.string.try_again)
    "done" -> SnapshotWords.Line(R.string.done)
    else -> null
}

/**
 * The amount field beside the sdk's snapshots, which come later than the keys
 * do: the field keeps what the user typed, and takes the snapshot's text only
 * when the sdk set it (Max, a new form).
 */
data class BittensorConvertField(
    val text: String = "",
    // the snapshot's amountGeneration the field last took its text from
    val generation: Long = 0,
) {
    /** The field after [convert]. */
    fun after(convert: BittensorConvertUi): BittensorConvertField =
        if (convert.amountGeneration == generation) this else BittensorConvertField(convert.amountText, convert.amountGeneration)

    /** The field after the user typed [typed]. */
    fun typed(typed: String): BittensorConvertField = copy(text = typed)

    /** What [convert] shows is about the amount in the field, so it may be confirmed. */
    fun matches(convert: BittensorConvertUi): Boolean = text == convert.amountText
}
