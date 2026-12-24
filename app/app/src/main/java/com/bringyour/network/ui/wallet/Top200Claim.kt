package com.bringyour.network.ui.wallet

import com.bringyour.network.R
import com.bringyour.sdk.SnFleetClaimSnapshot

/*
 * The network's Top 200 spot as the sdk last said it (sdk
 * SnFleetClaimSnapshot, apple/BTEASY.md, Claiming a Top 200 spot), and the
 * words for its text ids. The sdk decides the state, the texts, the one button
 * and the device's own row; the screen draws them and calls the action.
 */

/** The snapshot as plain values, for the screens. */
data class Top200ClaimUi(
    val version: Long = 0,
    // false until the first answer or failure: the skeleton
    val loaded: Boolean = false,
    // text ids, "" to draw nothing
    val titleId: String = "",
    val bodyId: String = "",
    val detailId: String = "",
    val warningId: String = "",
    // the one primary button, a Sdk.SnFleetClaimAction*
    val action: String = "",
    val actionLabelId: String = "",
    val actionEnabled: Boolean = false,
    val busy: Boolean = false,
    // the Earnings tile's button claims, else it only opens the screen
    val tileTaps: Boolean = false,
    // what the texts take
    val dateMillis: Long = 0,
    val amountText: String = "",
    val addressText: String = "",
    val soldText: String = "",
    val receivedText: String = "",
    val showsProgress: Boolean = false,
    val chosen: Long = 0,
    val ready: Long = 0,
    val bound: Long = 0,
    val stillToUpdate: Long = 0,
    // the wallet path: the message and the key that signs it, or the command
    val walletMessage: String = "",
    val walletAddress: String = "",
    val walletCommand: String = "",
    val guideUrl: String = "",
    // this device's own row, "" for none, and its link, a Sdk.SnFleetClaimDeviceAction*
    val deviceTextId: String = "",
    val deviceDateMillis: Long = 0,
    val deviceAction: String = "",
    val deviceActionLabelId: String = "",
    val deviceBusy: Boolean = false,
    // the one notification: 0 with remindKnown takes it back
    val remindKnown: Boolean = false,
    val remindAtMillis: Long = 0,
    val fundsDisclaimer: String = "",
)

/** Copies the sdk's snapshot. Off the main thread: every field is a call into the sdk. */
internal fun top200ClaimUi(snapshot: SnFleetClaimSnapshot): Top200ClaimUi = Top200ClaimUi(
    version = snapshot.version,
    loaded = snapshot.loaded,
    titleId = snapshot.titleId.orEmpty(),
    bodyId = snapshot.bodyId.orEmpty(),
    detailId = snapshot.detailId.orEmpty(),
    warningId = snapshot.warningId.orEmpty(),
    action = snapshot.action.orEmpty(),
    actionLabelId = snapshot.actionLabelId.orEmpty(),
    actionEnabled = snapshot.actionEnabled,
    busy = snapshot.busy,
    tileTaps = snapshot.tileTaps,
    dateMillis = snapshot.dateMillis,
    amountText = snapshot.amountText.orEmpty(),
    addressText = snapshot.addressText.orEmpty(),
    soldText = snapshot.soldText.orEmpty(),
    receivedText = snapshot.receivedText.orEmpty(),
    showsProgress = snapshot.showsProgress,
    chosen = snapshot.chosen,
    ready = snapshot.ready,
    bound = snapshot.bound,
    stillToUpdate = snapshot.stillToUpdate,
    walletMessage = snapshot.walletMessage.orEmpty(),
    walletAddress = snapshot.walletAddress.orEmpty(),
    walletCommand = snapshot.walletCommand.orEmpty(),
    guideUrl = snapshot.guideUrl.orEmpty(),
    deviceTextId = snapshot.deviceTextId.orEmpty(),
    deviceDateMillis = snapshot.deviceDateMillis,
    deviceAction = snapshot.deviceAction.orEmpty(),
    deviceActionLabelId = snapshot.deviceActionLabelId.orEmpty(),
    deviceBusy = snapshot.deviceBusy,
    remindKnown = snapshot.remindKnown,
    remindAtMillis = snapshot.remindAtMillis,
    fundsDisclaimer = snapshot.fundsDisclaimer.orEmpty(),
)

/**
 * The words for one of the snapshot's text ids, with what [claim] says they
 * take; null for "" and for an id this app has no words for. [dateText] writes
 * unix milliseconds as a date and time.
 */
internal fun top200ClaimWords(id: String, claim: Top200ClaimUi, dateText: (Long) -> String): SnapshotWords? = when (id) {
    "earnings_top200_claiming_soon" -> SnapshotWords.Line(R.string.earnings_top200_claiming_soon)
    "earnings_top200_claiming_soon_body" -> SnapshotWords.Line(R.string.earnings_top200_claiming_soon_body)
    "earnings_top200_see_board" -> SnapshotWords.Line(R.string.earnings_top200_see_board)
    "claim_your_spot" -> SnapshotWords.Line(R.string.claim_your_spot)
    "leaderboard_protocol_claim_warning" -> SnapshotWords.Line(R.string.leaderboard_protocol_claim_warning)
    "bittensor_key_set_up" -> SnapshotWords.Line(R.string.bittensor_key_set_up)
    "bittensor_choose_wallet" -> SnapshotWords.Line(R.string.bittensor_choose_wallet)
    "bittensor_manual_copy_command" -> SnapshotWords.Line(R.string.bittensor_manual_copy_command)
    "bittensor_key_failure_keychain" -> SnapshotWords.Line(R.string.bittensor_key_failure_keychain)
    "bittensor_error_message_mismatch" -> SnapshotWords.Line(R.string.bittensor_error_message_mismatch)
    "continue_txt" -> SnapshotWords.Line(R.string.continue_txt)
    "try_again" -> SnapshotWords.Line(R.string.try_again)
    "top200_claim_owner_title" -> SnapshotWords.Line(R.string.top200_claim_owner_title)
    "top200_claim_owner_body" -> SnapshotWords.Line(R.string.top200_claim_owner_body)
    "top200_claim_no_payout_title" -> SnapshotWords.Line(R.string.top200_claim_no_payout_title)
    "top200_claim_no_payout_body" -> SnapshotWords.Line(R.string.top200_claim_no_payout_body)
    "top200_claim_not_yet_title" -> SnapshotWords.Line(R.string.top200_claim_not_yet_title)
    "top200_claim_not_yet_body" -> SnapshotWords.Line(R.string.top200_claim_not_yet_body)
    "top200_claim_ready_body" -> SnapshotWords.Line(R.string.top200_claim_ready_body)
    "top200_claim_ready_cost" -> SnapshotWords.Line(R.string.top200_claim_ready_cost)
    "top200_claim_ready_cost_wallet" -> SnapshotWords.Line(R.string.top200_claim_ready_cost_wallet)
    "top200_claim_again_title" -> SnapshotWords.Line(R.string.top200_claim_again_title)
    "top200_claim_again_body" -> SnapshotWords.Line(R.string.top200_claim_again_body)
    "top200_claim_new_key_title" -> SnapshotWords.Line(R.string.top200_claim_new_key_title)
    "top200_claim_new_key_body" -> SnapshotWords.Line(R.string.top200_claim_new_key_body)
    "top200_claim_wallet_sign_title" -> SnapshotWords.Line(R.string.top200_claim_wallet_sign_title)
    "top200_claim_wallet_sign_body" -> SnapshotWords.Line(R.string.top200_claim_wallet_sign_body)
    "top200_claim_wallet_register_title" -> SnapshotWords.Line(R.string.top200_claim_wallet_register_title)
    "top200_claim_wallet_register_body" -> SnapshotWords.Line(R.string.top200_claim_wallet_register_body, listOf(claim.amountText))
    "top200_claim_window_title" -> SnapshotWords.Line(R.string.top200_claim_window_title)
    "top200_claim_window_body" -> SnapshotWords.Line(R.string.top200_claim_window_body, listOf(dateText(claim.dateMillis)))
    "top200_claim_cost_title" -> SnapshotWords.Line(R.string.top200_claim_cost_title)
    "top200_claim_cost_body" -> SnapshotWords.Line(R.string.top200_claim_cost_body)
    "top200_claim_top_up_title" -> SnapshotWords.Line(R.string.top200_claim_top_up_title)
    "top200_claim_top_up_body" -> SnapshotWords.Line(R.string.top200_claim_top_up_body)
    "top200_claim_convert_all_title" -> SnapshotWords.Line(R.string.top200_claim_convert_all_title)
    "top200_claim_convert_all_body" -> SnapshotWords.Line(
        R.string.top200_claim_convert_all_body,
        listOf(claim.soldText, claim.receivedText, claim.amountText),
    )
    "top200_claim_convert_all_confirm" -> SnapshotWords.Line(R.string.top200_claim_convert_all_confirm)
    "top200_claim_needs_device_title" -> SnapshotWords.Line(R.string.top200_claim_needs_device_title)
    "top200_claim_needs_device_update" -> SnapshotWords.Line(R.string.top200_claim_needs_device_update)
    "top200_claim_needs_device_online" -> SnapshotWords.Line(R.string.top200_claim_needs_device_online)
    "top200_claim_needs_device_stopped" -> SnapshotWords.Line(R.string.top200_claim_needs_device_stopped)
    "top200_claim_converting_title" -> SnapshotWords.Line(R.string.top200_claim_converting_title)
    "top200_claim_converting_body" -> SnapshotWords.Line(R.string.top200_claim_converting_body)
    "top200_claim_funds_title" -> SnapshotWords.Line(R.string.top200_claim_funds_title)
    "top200_claim_funds_body" -> SnapshotWords.Line(R.string.top200_claim_funds_body, listOf(claim.amountText))
    "top200_claim_registering_title" -> SnapshotWords.Line(R.string.top200_claim_registering_title)
    "top200_claim_registering_body" -> SnapshotWords.Line(R.string.top200_claim_registering_body)
    "top200_claim_choosing_title" -> SnapshotWords.Line(R.string.top200_claim_choosing_title)
    "top200_claim_choosing_body" -> SnapshotWords.Line(R.string.top200_claim_choosing_body)
    "top200_claim_publishing_title" -> SnapshotWords.Line(R.string.top200_claim_publishing_title)
    "top200_claim_publishing_body" -> SnapshotWords.Line(R.string.top200_claim_publishing_body)
    "top200_claim_devices_title" -> SnapshotWords.Line(R.string.top200_claim_devices_title)
    "top200_claim_devices_body" -> SnapshotWords.Line(R.string.top200_claim_devices_body, listOf(claim.ready, claim.chosen))
    "top200_claim_done_title" -> SnapshotWords.Line(R.string.top200_claim_done_title)
    "top200_claim_done_body" -> SnapshotWords.Counted(R.plurals.top200_claim_done_body, claim.bound)
    "top200_claim_done_renew" -> SnapshotWords.Line(R.string.top200_claim_done_renew)
    "top200_claim_elsewhere_title" -> SnapshotWords.Line(R.string.top200_claim_elsewhere_title)
    "top200_claim_elsewhere_body" -> SnapshotWords.Line(R.string.top200_claim_elsewhere_body)
    "top200_claim_failed_title" -> SnapshotWords.Line(R.string.top200_claim_failed_title)
    "top200_claim_error_no_store" -> SnapshotWords.Line(R.string.top200_claim_error_no_store)
    "top200_claim_error_server" -> SnapshotWords.Line(R.string.top200_claim_error_server)
    "top200_claim_error_chain" -> SnapshotWords.Line(R.string.top200_claim_error_chain)
    "top200_claim_error_refused" -> SnapshotWords.Line(R.string.top200_claim_error_refused)
    "top200_claim_error_list" -> SnapshotWords.Line(R.string.top200_claim_error_list)
    "top200_claim_error_top_up" -> SnapshotWords.Line(R.string.top200_claim_error_top_up)
    "top200_claim_error_closed" -> SnapshotWords.Line(R.string.top200_claim_error_closed)
    "top200_claim_error_old_key" -> SnapshotWords.Line(R.string.top200_claim_error_old_key)
    "top200_claim_device_joining" -> SnapshotWords.Line(R.string.top200_claim_device_joining, listOf(dateText(claim.deviceDateMillis)))
    "top200_claim_device_in" -> SnapshotWords.Line(R.string.top200_claim_device_in)
    "top200_claim_device_left" -> SnapshotWords.Line(R.string.top200_claim_device_left, listOf(dateText(claim.deviceDateMillis)))
    "top200_claim_device_left_now" -> SnapshotWords.Line(R.string.top200_claim_device_left_now)
    "top200_claim_device_stopped" -> SnapshotWords.Line(R.string.top200_claim_device_stopped)
    "top200_claim_leave_failed" -> SnapshotWords.Line(R.string.top200_claim_leave_failed)
    "top200_claim_leave" -> SnapshotWords.Line(R.string.top200_claim_leave)
    "top200_claim_rejoin" -> SnapshotWords.Line(R.string.top200_claim_rejoin)
    else -> null
}
