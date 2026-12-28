package com.bringyour.network.ui.wallet

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.bringyour.network.R
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URDialog
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.gravityCondensedFamily
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/*
 * The claim relay on Earnings (the mocks' flow 4): under the Settlement v2
 * tile's balances, who claims and why a balance is still pending, Claim now
 * with its limit, or, while the relay isn't claiming, the device's own claim
 * with its gas key; once URnetwork has claimed it, what its claim paid, where
 * it landed and its transaction (4d); and the claim dialog Claim now opens.
 * The sdk's claim status decides every line here (SnClaimStatus); these only
 * word it.
 */

const val EARNINGS_CLAIM_RELAY_CLAIM_NOW_TAG = "earnings-claim-relay-claim-now"
const val EARNINGS_CLAIM_RELAY_SELF_CLAIM_TAG = "earnings-claim-relay-self-claim"
const val EARNINGS_CLAIM_RELAY_CLAIMED_TAG = "earnings-claim-relay-claimed"
const val EARNINGS_CLAIM_RELAY_TRANSACTION_TAG = "earnings-claim-relay-transaction"

/**
 * Who claims, why the balance is still pending, and on the tile Claim now, or
 * the device's own claim while the relay isn't claiming, or once URnetwork
 * has claimed it, the claimed state.
 */
@Composable
fun SnClaimRelaySection(
    status: SnClaimStatusState,
    onClaimNow: () -> Unit,
    onSelfClaim: () -> Unit,
    formatAlpha: (Long) -> String,
    shortSs58: (String) -> String,
    // in the claim dialog, which has its own Claim now and claimed state
    inDialog: Boolean,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (status.relayClaims) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Sync,
                    contentDescription = null,
                    tint = BlueMedium,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    stringResource(id = R.string.sn_claim_relay_for_you),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
        if (!inDialog && status.showsClaimed) {
            // nothing is left to claim: what URnetwork's claim paid, where it
            // landed, its transaction, and when Claim now is back
            Spacer(modifier = Modifier.height(12.dp))
            SnClaimRelayClaimed(
                status = status,
                shortSs58 = shortSs58,
                txUrl = status.claimTxUrl,
            )
            SnClaimRelayAgainOn(status = status, centered = false)
            return@Column
        }
        if (0 < status.claimableRao) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Top) {
                if (inDialog) {
                    // the dialog's rows carry the Pending pill
                    Icon(
                        Icons.Filled.Schedule,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(16.dp),
                    )
                } else {
                    SnClaimRelayPill(stringResource(id = R.string.pending_data_key))
                }
                Spacer(modifier = Modifier.width(8.dp))
                SnClaimRelayReason(status = status, modifier = Modifier.weight(1f))
            }
        }
        if (!inDialog) {
            Spacer(modifier = Modifier.height(16.dp))
            if (status.relayClaims) {
                URButton(
                    onClick = onClaimNow,
                    style = ButtonStyle.SECONDARY,
                    enabled = status.claimNowAvailable,
                    modifier = Modifier.testTag(EARNINGS_CLAIM_RELAY_CLAIM_NOW_TAG),
                ) { buttonTextStyle ->
                    Text(stringResource(id = R.string.sn_claim_relay_claim_now), style = buttonTextStyle)
                }
                SnClaimNowNote(status = status, eachColdkey = false)
            } else {
                URButton(onClick = {}, style = ButtonStyle.SECONDARY, enabled = false) { buttonTextStyle ->
                    Text(stringResource(id = R.string.sn_claim_relay_claim_now), style = buttonTextStyle)
                }
                SnClaimRelayNote(stringResource(id = R.string.sn_claim_relay_waits_for_relay))
                if (status.selfClaimAvailable) {
                    BittensorKeyCardLink(
                        text = stringResource(id = R.string.sn_claim_relay_self_claim),
                        onClick = onSelfClaim,
                        testTag = EARNINGS_CLAIM_RELAY_SELF_CLAIM_TAG,
                    )
                }
            }
        }
    }
}

/** Why a balance is still pending (sdk SnClaimReason*). */
@Composable
fun SnClaimRelayReason(status: SnClaimStatusState, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        when (status.reason) {
            Sdk.SnClaimReasonUnderThreshold -> {
                SnClaimRelayReasonTitle(stringResource(id = R.string.sn_claim_relay_under_threshold))
                if (0 < status.automaticThresholdTaoRao) {
                    if (0 < status.automaticThresholdRao) {
                        SnClaimRelayReasonDetail(
                            stringResource(
                                id = R.string.sn_claim_relay_under_threshold_body,
                                EarningsFormat.taoAmount(status.automaticThresholdTaoRao),
                                EarningsFormat.approx(status.automaticThresholdRao),
                            )
                        )
                    } else {
                        SnClaimRelayReasonDetail(
                            stringResource(
                                id = R.string.sn_claim_relay_under_threshold_no_price,
                                EarningsFormat.taoAmount(status.automaticThresholdTaoRao),
                            )
                        )
                    }
                }
            }
            Sdk.SnClaimReasonQueued -> SnClaimRelayReasonTitle(stringResource(id = R.string.sn_claim_relay_queued))
            Sdk.SnClaimReasonCapReached -> SnClaimRelayReasonTitle(stringResource(id = R.string.sn_claim_relay_cap))
            Sdk.SnClaimReasonRefused -> SnClaimRelayReasonTitle(stringResource(id = R.string.sn_claim_relay_refused))
            Sdk.SnClaimReasonRelayNotRunning -> {
                SnClaimRelayReasonTitle(stringResource(id = R.string.sn_claim_relay_not_running))
                SnClaimRelayReasonDetail(stringResource(id = R.string.sn_claim_relay_waits))
            }
            Sdk.SnClaimReasonRelayPaused -> {
                SnClaimRelayReasonTitle(stringResource(id = R.string.sn_claim_relay_paused))
                SnClaimRelayReasonDetail(stringResource(id = R.string.sn_claim_relay_waits))
            }
            else -> {}
        }
    }
}

/** Under Claim now: who pays and how often, or why it can't be tapped now (sdk SnClaimNowReason*). */
@Composable
fun SnClaimNowNote(status: SnClaimStatusState, eachColdkey: Boolean) {
    val text = if (status.claimNowAvailable) {
        // the period is a count: each language reads it in its own plural form
        when {
            status.claimNowPeriodDays <= 0 -> null
            eachColdkey -> pluralStringResource(id = R.plurals.sn_claim_relay_claim_now_paid_each, count = status.claimNowPeriodDays.toInt(), status.claimNowPeriodDays)
            else -> pluralStringResource(id = R.plurals.sn_claim_relay_claim_now_paid, count = status.claimNowPeriodDays.toInt(), status.claimNowPeriodDays)
        }
    } else {
        when (status.claimNowReason) {
            Sdk.SnClaimNowReasonUnderFloor ->
                if (0 < status.transferFloorTaoRao) {
                    stringResource(id = R.string.sn_claim_relay_under_floor, EarningsFormat.taoAmount(status.transferFloorTaoRao))
                } else {
                    null
                }
            Sdk.SnClaimNowReasonRequested -> snClaimNowQueuedText(status)
            Sdk.SnClaimNowReasonLimit ->
                if (0 < status.claimNowNextAtMillis) {
                    stringResource(id = R.string.sn_claim_relay_again_on, snClaimNowDate(status.claimNowNextAtMillis))
                } else {
                    null
                }
            else -> null
        }
    }
    text?.let { SnClaimRelayNote(it) }
}

/**
 * Claim now queued (the mocks' 4c), as the relay runs it (owner, 2026-11-11; BTEASY.md,
 * Claim now and the daily cap): taps go out ahead of the automatic claims, the oldest
 * first, as each day's budget allows, so no day is promised; and the coldkey's limit
 * starts when URnetwork pays this claim, not at the tap, so the next Claim now opens the
 * relay's period after it goes through. No period, no second line.
 */
@Composable
fun snClaimNowQueuedText(status: SnClaimStatusState): String {
    val queued = stringResource(id = R.string.sn_claim_relay_requested)
    if (status.claimNowPeriodDays <= 0) return queued
    // the period is a count: each language reads it in its own plural form
    val period = pluralStringResource(id = R.plurals.sn_claim_relay_requested_period, count = status.claimNowPeriodDays.toInt(), status.claimNowPeriodDays)
    return "$queued\n$period"
}

/** In the claimed state: the day Claim now is available again, while its limit holds. */
@Composable
private fun SnClaimRelayAgainOn(status: SnClaimStatusState, centered: Boolean) {
    if (0 < status.claimNowNextAtMillis) {
        SnClaimRelayNote(
            stringResource(id = R.string.sn_claim_relay_again_on, snClaimNowDate(status.claimNowNextAtMillis)),
            centered = centered,
        )
    }
}

/** The day Claim now is available again, in the reader's own form. */
@Composable
private fun snClaimNowDate(millis: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    return DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(locale)
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(millis))
}

@Composable
private fun SnClaimRelayNote(text: String, centered: Boolean = false) {
    Spacer(modifier = Modifier.height(8.dp))
    if (centered) {
        Text(
            text,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            textAlign = TextAlign.Center,
        )
    } else {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
    }
}

@Composable
private fun SnClaimRelayReasonTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
    )
}

@Composable
private fun SnClaimRelayReasonDetail(text: String) {
    Spacer(modifier = Modifier.height(2.dp))
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = TextMuted,
    )
}

// Pending in grey, Claimed in blue, as the mocks' pills
@Composable
internal fun SnClaimRelayPill(text: String, color: Color = TextMuted) {
    Text(
        text,
        modifier = Modifier
            .background(color.copy(alpha = 0.2f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
        color = if (color == TextMuted) Color.Unspecified else color,
    )
}

/** The explorer's page of a claim's transaction, as the sdk names it. */
@Composable
private fun SnClaimRelayTransactionLink(url: String) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .clickable {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
            }
            .padding(vertical = 4.dp)
            .testTag(EARNINGS_CLAIM_RELAY_TRANSACTION_TAG),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(id = R.string.transaction),
            style = MaterialTheme.typography.bodyMedium,
            color = BlueMedium,
        )
        Spacer(modifier = Modifier.width(4.dp))
        Icon(
            Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = null,
            tint = BlueMedium,
            modifier = Modifier.size(14.dp),
        )
    }
}

/**
 * The claimed state (the mocks' 4d): URnetwork's claim is the latest and
 * nothing is claimable now. The store's one sentence for it on every app,
 * sn_claim_relay_claimed, "Claimed by URnetwork. … SN25α is on your key, …",
 * from what the sdk's claim status names (ClaimAmountRao, ColdkeySs58), or
 * Claimed alone without an amount or a key to name; then its transaction
 * (ClaimTxUrl). The sentence names SN25α, so the amount carries no symbol.
 */
@Composable
private fun SnClaimRelayClaimed(
    status: SnClaimStatusState,
    shortSs58: (String) -> String,
    // URnetwork's transaction, where no row links it: "" for none
    txUrl: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Green.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
            .border(1.dp, Green.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
            .padding(12.dp)
            .testTag(EARNINGS_CLAIM_RELAY_CLAIMED_TAG),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = Green,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            if (0 < status.claimAmountRao && status.coldkeySs58.isNotEmpty()) {
                Text(
                    stringResource(
                        id = R.string.sn_claim_relay_claimed,
                        EarningsFormat.alphaAmount(status.claimAmountRao),
                        shortSs58(status.coldkeySs58),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Text(
                    stringResource(id = R.string.claim_confirmed),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Green,
                )
            }
            if (txUrl.isNotEmpty()) {
                SnClaimRelayTransactionLink(txUrl)
            }
        }
    }
}

/**
 * The claim sheet's rows (snClaimRelayRows): each pool account, named by its
 * kind, with what it holds to claim, Pending, or Below the claim minimum
 * while that is under the transfer floor, or what URnetwork's claim paid,
 * Claimed, with that claim's transaction under it. A network paid to more
 * than one coldkey names each row's. Each pool the relay could not read
 * follows, unavailable, never zero.
 */
@Composable
private fun SnClaimRelayRows(
    rows: List<SnClaimRelayAccountState>,
    formatAlpha: (Long) -> String,
    shortSs58: (String) -> String,
    // the relay's transfer floor, 0 for none: any pool's account under it is Below the claim minimum
    transferFloorRao: Long,
    unavailablePools: List<SnLedgerPool>,
    // every pool of the relay's answer, which names the rows (snClaimRelayPools)
    pools: List<SnLedgerPool>,
    // the tile's rows leave Pending to the reason under them
    pendingPill: Boolean = true,
) {
    val coldkeys = rows.map { it.coldkeySs58 }.distinct().size
    Column(modifier = Modifier.fillMaxWidth()) {
        rows.forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val pool = snLedgerPoolNameText(snLedgerPoolName(row.pool, pools))
                Text(
                    if (1 < coldkeys) "$pool · ${shortSs58(row.coldkeySs58)}" else pool,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                val amountRao = if (row.showsClaimed) row.claimAmountRao else row.claimableRao
                if (0 < amountRao) {
                    Text(
                        formatAlpha(amountRao),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                when (snClaimRelayRowStatus(row, transferFloorRao)) {
                    SnClaimRelayRowStatus.CLAIMED ->
                        SnClaimRelayPill(stringResource(id = R.string.claim_confirmed), color = BlueMedium)
                    SnClaimRelayRowStatus.UNDER_FLOOR ->
                        SnClaimRelayPill(stringResource(id = R.string.sn_ledger_pool_under_floor))
                    SnClaimRelayRowStatus.PENDING -> if (pendingPill) {
                        SnClaimRelayPill(stringResource(id = R.string.pending_data_key))
                    }
                }
            }
            if (row.showsClaimed && row.claimTxUrl.isNotEmpty()) {
                SnClaimRelayTransactionLink(row.claimTxUrl)
            }
        }
        unavailablePools.forEach { pool ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    snLedgerPoolNameText(snLedgerPoolName(pool, pools)),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    stringResource(id = R.string.sn_ledger_pool_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )
            }
        }
    }
}

/**
 * Under the Settlement v2 tile's claimable for a network with no wallet on
 * this device: the pools it adds up and the ones the relay could not read
 * (snClaimRelayTileRows), as the claim sheet's rows; nothing while one
 * operator pool says it all.
 */
@Composable
internal fun SnClaimRelayTilePools(
    status: SnClaimStatusState,
    formatAlpha: (Long) -> String,
    shortSs58: (String) -> String,
) {
    val rows = snClaimRelayTileRows(status)
    if (rows.isEmpty() && status.unavailablePools.isEmpty()) {
        return
    }
    Spacer(modifier = Modifier.height(8.dp))
    SnClaimRelayRows(
        rows = rows,
        formatAlpha = formatAlpha,
        shortSs58 = shortSs58,
        transferFloorRao = status.transferFloorRao,
        unavailablePools = status.unavailablePools,
        pools = snClaimRelayPools(status),
        pendingPill = false,
    )
}

/**
 * Claim now, from the Settlement v2 tile: the balance, where it lands, each
 * pool account's, why it's still pending, and Claim now or why it can't act,
 * with the device's own claim as the fallback; once URnetwork has claimed it
 * (ShowsClaimed), what it paid with its transaction, Done, and when Claim now
 * is back. It shows the claim sheet's disclaimer (sdk place claim_sheet):
 * claims land on the consent's coldkey, wherever its key is.
 */
@Composable
fun ClaimRelayDialog(
    visible: Boolean,
    status: SnClaimStatusState?,
    outcome: SnClaimNowOutcome?,
    claimingNow: Boolean,
    fundsDisclaimer: String,
    onClaimNow: () -> Unit,
    onSelfClaim: () -> Unit,
    onDismiss: () -> Unit,
    formatAlpha: (Long) -> String,
    shortSs58: (String) -> String,
) {
    URDialog(
        visible = visible,
        onDismiss = onDismiss,
    ) {
        val claimed = status != null && !status.unavailable && status.showsClaimed
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                stringResource(id = R.string.claim_alpha_title),
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                stringResource(id = R.string.sn_ledger_title),
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted
            )

            Spacer(modifier = Modifier.height(16.dp))

            if (status != null && !status.unavailable) {
                // with none of the coldkey's pools read there is no total, only the unavailable rows
                if (snClaimRelayTotalKnown(status)) {
                    Text(
                        stringResource(id = R.string.sn_ledger_claimable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                    Text(
                        formatAlpha(status.claimableRao),
                        style = TextStyle(
                            fontFamily = gravityCondensedFamily,
                            fontWeight = FontWeight(900),
                            fontSize = 40.sp,
                            color = TextPrimary
                        )
                    )
                }
                if (status.coldkeySs58.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        stringResource(id = R.string.sn_claim_relay_lands_on, shortSs58(status.coldkeySs58)),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                val rows = snClaimRelayRows(status)
                if (rows.isNotEmpty() || status.unavailablePools.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    SnClaimRelayRows(
                        rows = rows,
                        formatAlpha = formatAlpha,
                        shortSs58 = shortSs58,
                        transferFloorRao = status.transferFloorRao,
                        unavailablePools = status.unavailablePools,
                        pools = snClaimRelayPools(status),
                    )
                }
                if (claimed) {
                    // 4d: the claimed banner, its transaction where no row
                    // links it, then Done, and when Claim now is back
                    Spacer(modifier = Modifier.height(12.dp))
                    SnClaimRelayClaimed(
                        status = status,
                        shortSs58 = shortSs58,
                        txUrl = if (rows.any { it.showsClaimed && it.claimTxUrl.isNotEmpty() }) "" else status.claimTxUrl,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    URButton(onClick = onDismiss) { buttonTextStyle ->
                        Text(stringResource(id = R.string.done), style = buttonTextStyle)
                    }
                    SnClaimRelayAgainOn(status = status, centered = true)
                } else {
                    Spacer(modifier = Modifier.height(12.dp))
                    SnClaimRelaySection(
                        status = status,
                        onClaimNow = {},
                        onSelfClaim = onSelfClaim,
                        formatAlpha = formatAlpha,
                        shortSs58 = shortSs58,
                        inDialog = true,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    when (outcome) {
                        SnClaimNowOutcome.Requested -> {
                            Text(
                                snClaimNowQueuedText(status),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            URButton(onClick = {}, enabled = false) { buttonTextStyle ->
                                Text(stringResource(id = R.string.sn_claim_relay_queued_button), style = buttonTextStyle)
                            }
                        }
                        is SnClaimNowOutcome.Refused -> SnClaimNowNote(
                            status = status.copy(
                                claimNowAvailable = false,
                                claimNowReason = outcome.reason,
                                claimNowNextAtMillis = outcome.nextAtMillis,
                            ),
                            eachColdkey = true,
                        )
                        is SnClaimNowOutcome.Failed -> Text(
                            snClaimNowFailureRes(outcome.failure)?.let { stringResource(id = it) }
                                ?: outcome.failure.detail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Red
                        )
                        null -> if (status.relayClaims) {
                            URButton(
                                onClick = onClaimNow,
                                enabled = status.claimNowAvailable,
                                isProcessing = claimingNow,
                                modifier = Modifier.testTag(EARNINGS_CLAIM_RELAY_CLAIM_NOW_TAG),
                            ) { buttonTextStyle ->
                                Text(stringResource(id = R.string.sn_claim_relay_claim_now), style = buttonTextStyle)
                            }
                            SnClaimNowNote(status = status, eachColdkey = true)
                        } else {
                            SnClaimRelayNote(stringResource(id = R.string.sn_claim_relay_waits_for_relay))
                        }
                    }
                    if (status.selfClaimAvailable) {
                        BittensorKeyCardLink(
                            text = stringResource(id = R.string.sn_claim_relay_self_claim),
                            onClick = onSelfClaim,
                            testTag = EARNINGS_CLAIM_RELAY_SELF_CLAIM_TAG,
                        )
                    }
                }
            } else {
                Text(
                    stringResource(id = R.string.sn_ledger_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Red
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            BittensorFundsDisclaimerText(disclaimer = fundsDisclaimer, boxed = true)
            // the claimed state's Done closes it
            if (!claimed) {
                Spacer(modifier = Modifier.height(16.dp))
                URButton(onClick = onDismiss, style = ButtonStyle.SECONDARY) { buttonTextStyle ->
                    Text(stringResource(id = R.string.close), style = buttonTextStyle)
                }
            }
        }
    }
}
