package com.bringyour.network.ui.account.netshares

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.sdk.Sdk

// another network's words are cut here: a long one must not push the line that says what it is off the screen
private const val NAME_LENGTH = 60

private val blanks = Regex("""[\s\p{Cntrl}]+""")

// the marks that turn the direction of what follows, which could make a name read as another one
private val turns = Regex("[\\u200e\\u200f\\u202a-\\u202e\\u2066-\\u2069]")

/** A name that somebody in another network chose, as one line of text. */
internal fun foreignName(name: String): String {
    val line = name.replace(turns, "").split(blanks).filter { it.isNotEmpty() }.joinToString(" ")
    return pageName(if (line.length <= NAME_LENGTH) line else line.take(NAME_LENGTH).trimEnd() + "\u2026")
}

/** The other network, by its name where there is one. */
@Composable
internal fun networkName(name: String): String = if (name.isBlank()) stringResource(R.string.netshare_other_network) else foreignName(name)

/** What tells the network apart, whatever it calls itself, beside its name wherever that stands. */
@Composable
internal fun networkIdLine(networkId: String): String? =
    if (networkId.isEmpty()) null else stringResource(R.string.netshare_network_id, pageAddress(networkId))

/** Where a share stands, whole. */
@Composable
internal fun shareState(share: NetworkShareUi): String = when (share.stateId) {
    Sdk.SidecarNetworkShareStateInvited -> stringResource(R.string.netshare_state_invited, pageDate(share.inviteEndsAtMillis, time = true))
    Sdk.SidecarNetworkShareStateInvitedElsewhere -> stringResource(R.string.netshare_state_invited_elsewhere)
    Sdk.SidecarNetworkShareStateAccepted -> stringResource(R.string.netshare_state_accepted, networkName(share.networkName))
    Sdk.SidecarNetworkShareStateRefused -> shareReason(share) ?: stringResource(R.string.netshare_state_refused)
    Sdk.SidecarNetworkShareStateOn ->
        stringResource(if (share.given) R.string.netshare_state_on else R.string.netshare_state_on_here, pageDate(share.endsAtMillis, time = true))
    Sdk.SidecarNetworkShareStateUnfinished -> stringResource(R.string.netshare_state_unfinished)
    Sdk.SidecarNetworkShareStateWaiting -> stringResource(R.string.netshare_state_waiting, networkName(share.networkName))
    Sdk.SidecarNetworkShareStateReady -> stringResource(R.string.netshare_state_ready)
    Sdk.SidecarNetworkShareStatePaused -> kitFacts(stringResource(R.string.netshare_state_paused), shareReason(share)).orEmpty()
    Sdk.SidecarNetworkShareStateEnded -> kitFacts(stringResource(R.string.netshare_state_ended), shareReason(share)).orEmpty()
    // a newer core's
    else -> pageName(share.stateId)
}

@Composable
private fun shareReason(share: NetworkShareUi): String? = when (share.reasonId) {
    Sdk.SidecarNetworkShareReasonNoRoom -> stringResource(R.string.netshare_reason_no_room)
    Sdk.SidecarNetworkShareReasonTooLarge -> stringResource(R.string.netshare_reason_too_large)
    Sdk.SidecarNetworkShareReasonOwnPlan -> stringResource(R.string.netshare_reason_own_plan)
    Sdk.SidecarNetworkShareReasonOwnStanding -> stringResource(R.string.netshare_reason_own_standing)
    Sdk.SidecarNetworkShareReasonOtherNetwork -> stringResource(R.string.netshare_reason_other_network)
    Sdk.SidecarNetworkShareReasonRenewal -> stringResource(R.string.netshare_reason_renewal, pageName(share.keyDeviceName))
    Sdk.SidecarNetworkShareReasonTime -> stringResource(R.string.netshare_reason_time)
    Sdk.SidecarNetworkShareReasonEndedThere -> stringResource(R.string.netshare_reason_ended_there)
    // over for everybody; the line leaves the list once the device that holds the storage is online
    Sdk.SidecarNetworkShareReasonEndedHere ->
        if (share.storageDeviceName.isEmpty()) stringResource(R.string.netshare_reason_ended_here_unnamed)
        else stringResource(R.string.netshare_reason_ended_here, pageName(share.storageDeviceName))
    // paused, it goes on by itself once that person is an admin again
    Sdk.SidecarNetworkShareReasonMakerLeft -> stringResource(
        when {
            share.stateId != Sdk.SidecarNetworkShareStatePaused -> R.string.netshare_reason_maker_left
            share.given -> R.string.netshare_reason_maker_no_admin
            else -> R.string.netshare_reason_accepter_no_admin
        },
    )
    Sdk.SidecarNetworkShareReasonAddressesChanged -> stringResource(R.string.netshare_reason_addresses_changed)
    Sdk.SidecarNetworkShareReasonTargetsGone -> stringResource(R.string.netshare_reason_targets_gone)
    else -> null
}

/** Why the person can't give or take here. */
internal fun shareBlocked(blockedId: String): Int? = when (blockedId) {
    Sdk.SidecarNetworkSharesBlockedNotAdmin -> R.string.netshare_blocked_not_admin
    Sdk.SidecarNetworkSharesBlockedDevice -> R.string.netshare_blocked_device
    Sdk.SidecarNetworkSharesBlockedPlan -> R.string.netshare_blocked_plan
    Sdk.SidecarNetworkSharesBlockedBetaOff -> R.string.coming_soon
    else -> null
}

/** What came of the last act. */
internal fun shareOutcome(outcomeId: String): Int = when (outcomeId) {
    Sdk.SidecarNetworkShareOutcomeInvited -> R.string.netshare_notice_invited
    Sdk.SidecarNetworkShareOutcomeAccepted -> R.string.netshare_notice_accepted
    Sdk.SidecarNetworkShareOutcomeOn -> R.string.netshare_notice_on
    Sdk.SidecarNetworkShareOutcomeUsing -> R.string.netshare_notice_using
    Sdk.SidecarNetworkShareOutcomeEnded -> R.string.netshare_notice_ended
    Sdk.SidecarNetworkShareOutcomeWithdrawn -> R.string.netshare_notice_withdrawn
    Sdk.SidecarNetworkShareOutcomeRemoved -> R.string.netshare_notice_removed
    Sdk.SidecarNetworkShareOutcomeChanged -> R.string.netshare_notice_changed
    Sdk.SidecarNetworkShareOutcomeNotConfirmed -> R.string.netshare_notice_not_confirmed
    Sdk.SidecarNetworkShareOutcomeNotAllowed -> R.string.team_reason_role
    Sdk.SidecarNetworkShareOutcomePlan -> R.string.netshare_blocked_plan
    Sdk.SidecarNetworkShareOutcomeStorageOffline -> R.string.unsent_error_holder_offline
    Sdk.SidecarNetworkShareOutcomeStanding -> R.string.netshare_reason_own_standing
    Sdk.SidecarNetworkShareOutcomeNoRoom -> R.string.netshare_look_no_room
    Sdk.SidecarNetworkShareOutcomeTooLarge -> R.string.netshare_look_too_large
    Sdk.SidecarNetworkShareOutcomeNoCode -> R.string.netshare_no_code
    Sdk.SidecarNetworkShareOutcomeOffline -> R.string.netshare_offline
    Sdk.SidecarNetworkShareOutcomeUnsure -> R.string.netshare_notice_unsure
    else -> R.string.storage_act_refused
}

/** Why a code that was entered can't be accepted, null where it can or is still looked up. */
internal fun lookRefusal(stateId: String): Int? = when (stateId) {
    Sdk.SidecarNetworkShareLookReading, Sdk.SidecarNetworkShareLookReady -> null
    Sdk.SidecarNetworkShareLookNoCode -> R.string.netshare_no_code
    Sdk.SidecarNetworkShareLookOwn -> R.string.netshare_look_own
    Sdk.SidecarNetworkShareLookNoRoom -> R.string.netshare_look_no_room
    Sdk.SidecarNetworkShareLookTooLarge -> R.string.netshare_look_too_large
    Sdk.SidecarNetworkShareLookOffline -> R.string.netshare_offline
    else -> R.string.storage_act_refused
}

/** The button and the title of an act's question. */
internal fun shareAct(actId: String): Int? = when (actId) {
    Sdk.SidecarNetworkShareActTurnOn -> R.string.netshare_turn_on
    Sdk.SidecarNetworkShareActUse -> R.string.netshare_use
    Sdk.SidecarNetworkShareActEnd -> R.string.netshare_end
    Sdk.SidecarNetworkShareActWithdraw -> R.string.netshare_withdraw
    Sdk.SidecarNetworkShareActRemove -> R.string.remove
    // a newer core's: its question couldn't be drawn
    else -> null
}

/** What URnetwork's servers learn by an act, null for nothing new. */
internal fun serversLearn(serversLearnId: String): Int? = when (serversLearnId) {
    Sdk.SidecarNetworkShareServersLearnTurnOn -> R.string.netshare_servers_turn_on
    Sdk.SidecarNetworkShareServersLearnUse -> R.string.netshare_servers_use
    else -> null
}

internal fun shareActEnds(actId: String): Boolean = actId == Sdk.SidecarNetworkShareActEnd || actId == Sdk.SidecarNetworkShareActWithdraw

internal fun shareActLine(actId: String): Int = when (actId) {
    Sdk.SidecarNetworkShareActUse -> R.string.netshare_use_line
    Sdk.SidecarNetworkShareActEnd -> R.string.netshare_end_line
    Sdk.SidecarNetworkShareActWithdraw -> R.string.netshare_withdraw_line
    else -> R.string.netshare_remove_line
}

internal fun shareLifetime(lifetimeId: String): Int? = when (lifetimeId) {
    Sdk.SidecarNetworkShareLifetimeHour -> R.string.filelink_hour
    Sdk.SidecarNetworkShareLifetimeDay -> R.string.filelink_day
    Sdk.SidecarNetworkShareLifetimeWeek -> R.string.filelink_week
    Sdk.SidecarNetworkShareLifetimeMonth -> R.string.filelink_month
    else -> null
}

@Composable
private fun targetKind(kindId: String): String? = when (kindId) {
    Sdk.SidecarNetworkShareKindDevice -> stringResource(R.string.netshare_kind_device)
    Sdk.SidecarNetworkShareKindService -> stringResource(R.string.netshare_kind_service)
    Sdk.SidecarNetworkShareKindSubnet -> stringResource(R.string.netshare_kind_subnet)
    else -> null
}

/** A target by its own name, else by its device's, and by where it is where it has neither. */
@Composable
internal fun targetName(target: NetworkShareTargetUi): String = when {
    target.name.isNotBlank() -> foreignName(target.name)
    target.deviceName.isNotBlank() -> foreignName(target.deviceName)
    target.address.isNotEmpty() -> pageAddress(target.address)
    target.hereAddress.isNotEmpty() -> pageAddress(target.hereAddress)
    else -> targetKind(target.kindId) ?: stringResource(R.string.netshare_targets)
}

/** What it is, and every address and port of it: the person decides by them, so none is cut. */
@Composable
internal fun targetLine(target: NetworkShareTargetUi): String? = kitFacts(
    targetKind(target.kindId),
    // a target without a name goes by its device's
    if (target.name.isBlank()) null else target.deviceName.ifBlank { null }?.let(::foreignName),
    target.address.ifEmpty { null }?.let(::pageAddress),
    target.protocol.ifEmpty { null }?.let { pageAddress(it.uppercase() + if (target.ports.isEmpty()) "" else " " + target.ports) }
        ?: target.ports.ifEmpty { null }?.let(::pageAddress),
    if (target.isGone) stringResource(R.string.netshare_target_gone) else null,
)
