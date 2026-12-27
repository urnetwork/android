package com.bringyour.network.ui.bot.balance

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitEdit
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.kitMore
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.kit.kitSpliced
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.sdk.SidecarComputeCreditRow
import com.bringyour.sdk.SidecarComputeSpendRowList
import com.bringyour.sdk.SidecarComputeViewSnapshot
import com.bringyour.sdk.SidecarReadState

/*
 * T7, the compute balance, as the sdk's controller has it, in plain values read
 * once off the main thread. Money is in nano-USD and times in unix millis, 0 for none.
 */

@Immutable
internal data class BalanceUi(
    val read: KitShown = kitShown("loading", "", false),
    // active, low, grace, suspended or closed
    val state: String = "",
    val balanceNanoUsd: Long = 0,
    val availableNanoUsd: Long = 0,
    val heldNanoUsd: Long = 0,
    val promoNanoUsd: Long = 0,
    val creditExpireMillis: Long = 0,
    val updateMillis: Long = 0,
    val atRiskEnclaveCount: Int = 0,
    val storageDeleteMillis: Long = 0,
    val storageDaysLeft: Long = 0,
    val reserves: List<ReserveUi> = emptyList(),
    val storageKeptNanoUsd: Long = 0,
    val storageByteCount: Long = 0,
    // what is kept isn't paid for. Never said of a balance that wasn't read, which has no files either
    val storagePaused: Boolean = false,
    val planRead: KitShown = read,
    val planName: String = "",
    val planCredits: Long = 0,
    val planMarket: String = "",
    val planRenewMillis: Long = 0,
    // its renewal is off: it ends then
    val planEnding: Boolean = false,
    val paygo: PaygoUi? = null,
    // a Sdk.SidecarComputePay* value
    val payAct: String = "",
    val spend: SpendUi = SpendUi(read),
    val terms: SearchTermsUi? = null,
    val redeem: RedeemUi = RedeemUi(),
    val activityRead: KitShown = read,
    val charges: KitWindow<ChargeUi> = KitWindow(emptyList(), KitNewest.First),
    val creditRead: KitShown = read,
    val credits: KitWindow<CreditUi> = KitWindow(emptyList(), KitNewest.First),
    val refund: RefundUi = RefundUi(),
)

@Immutable
internal data class ReserveUi(
    val enclaveId: String,
    val revision: String,
    val name: String,
    val endMillis: Long,
    val leftNanoUsd: Long,
    val renew: Boolean,
    // a Sdk.SidecarComputeAction* value of its last switch, and what its month lacked
    val state: String = "",
    val errorId: String = "",
    val needNanoUsd: Long = 0,
)

/** Pay as you go: what it adds at a time, and how much of its limit it added this month. */
@Immutable
internal data class PaygoUi(val state: String, val blockNanoUsd: Long, val addedNanoUsd: Long, val capNanoUsd: Long)

@Immutable
internal data class SpendUi(
    val read: KitShown = kitShown("loading", "", false),
    // a Sdk.SidecarComputeWindow* value
    val window: String = "",
    val dayCount: Int = 0,
    val startMillis: Long = 0,
    val endMillis: Long = 0,
    val firstChargeDay: String = "",
    val nanoUsd: Long = 0,
    val refundedNanoUsd: Long = 0,
    val savedNanoUsd: Long = 0,
    val days: List<SpendDayUi> = emptyList(),
    val services: List<ServiceUi> = emptyList(),
    val models: List<SpendRowUi> = emptyList(),
    val agentRead: KitShown = read,
    val agents: List<SpendRowUi> = emptyList(),
    // the agents' amounts are of the last days alone, whatever the window
    val agentsRecentOnly: Boolean = false,
)

@Immutable
internal data class SpendDayUi(val day: String, val nanoUsd: Long)

@Immutable
internal data class ServiceUi(
    val service: String,
    val nanoUsd: Long,
    val refundedNanoUsd: Long = 0,
    val modelCount: Int = 0,
    val searchCount: Long = 0,
)

@Immutable
internal data class SpendRowUi(
    val key: String,
    val name: String,
    val nanoUsd: Long,
    // -1 for nothing to say
    val cachedBasisPoints: Long = -1,
    val cacheWriteTokens: Long = 0,
)

@Immutable
internal data class SearchTermsUi(
    val version: String,
    val text: String,
    val acceptedMillis: Long,
    val accepted: Boolean,
    val current: Boolean,
    // a Sdk.SidecarComputeAction* value, and why it failed
    val state: String = "",
    val errorId: String = "",
)

@Immutable
internal data class RedeemUi(val state: String = "", val errorId: String = "", val nanoUsd: Long = 0, val expireMillis: Long = 0)

@Immutable
internal data class ChargeUi(
    override val key: String,
    // the UTC day it started in
    val day: String,
    val startMillis: Long,
    val service: String,
    // under 0 for a refund
    val nanoUsd: Long,
    val modelName: String = "",
    val agentName: String = "",
    val memberName: String = "",
    val enclaveName: String = "",
    val providerName: String = "",
    val searchCount: Long = 0,
    val overrunNanoUsd: Long = 0,
    val askedModel: String = "",
) : KitRowValue {
    override val group: String get() = day
}

/** The question whether to give a credit back to its card, and what came of it, all of it the controller's. */
@Immutable
internal data class RefundUi(
    val open: Boolean = false,
    // what is sent with a yes, empty for nothing to send
    val revision: String = "",
    // what would go back, and once it is done what did
    val nanoUsd: Long = 0,
    val staysNanoUsd: Long = 0,
    // null where the balance wasn't read
    val afterNanoUsd: Long? = null,
    // a Sdk.SidecarComputeAction* value, and why it failed
    val state: String = "",
    val errorId: String = "",
)

/** One credit that was added to the balance, and what became of it. */
@Immutable
internal data class CreditUi(
    override val key: String,
    // the UTC day it was added on
    val day: String,
    // a Sdk.SidecarComputeCredit* kind and state
    val kind: String,
    val state: String,
    val nanoUsd: Long,
    val leftNanoUsd: Long = 0,
    val expireMillis: Long = 0,
    val expiredNanoUsd: Long = 0,
    val refundedNanoUsd: Long = 0,
    // how much longer all credit is valid, of the kind that adds none
    val extendedDays: Int = 0,
    // who gives the rest back, a Sdk.SidecarComputeRefundBy* value, empty for nobody
    val refundBy: String = "",
    val refundUntilMillis: Long = 0,
) : KitRowValue {
    override val group: String get() = day
}

/** The [snapshot] as plain values: the rows of the activity and the credits are the changes to [previous]'s, and its others are whole. */
internal fun balanceUi(snapshot: SidecarComputeViewSnapshot, previous: BalanceUi?): BalanceUi = BalanceUi(
    read = shown(snapshot.read),
    state = snapshot.state,
    balanceNanoUsd = snapshot.balanceNanoUsd,
    availableNanoUsd = snapshot.availableNanoUsd,
    heldNanoUsd = snapshot.heldNanoUsd,
    promoNanoUsd = snapshot.promoNanoUsd,
    creditExpireMillis = snapshot.creditExpireMillis,
    updateMillis = snapshot.updateMillis,
    atRiskEnclaveCount = snapshot.atRiskEnclaveCount.toInt(),
    storageDeleteMillis = snapshot.storageDeleteMillis,
    storageDaysLeft = snapshot.storageDaysLeft,
    reserves = List(snapshot.reserves.len().toInt()) { i ->
        snapshot.reserves.get(i.toLong()).let {
            ReserveUi(it.enclaveId, it.revision, it.name, it.endMillis, it.leftNanoUsd, it.renew, it.state, it.errorId, it.needNanoUsd)
        }
    },
    storageKeptNanoUsd = snapshot.storageKeptNanoUsd,
    storageByteCount = snapshot.storageByteCount,
    storagePaused = 0 < snapshot.storageByteCount && !snapshot.storageFunded,
    planRead = shown(snapshot.planRead),
    planName = snapshot.planName,
    planCredits = snapshot.planCredits,
    planMarket = snapshot.planMarket,
    planRenewMillis = snapshot.planRenewMillis,
    planEnding = snapshot.planEnding,
    paygo = snapshot.paygoState.takeIf { it.isNotEmpty() }?.let {
        PaygoUi(it, snapshot.paygoBlockNanoUsd, snapshot.paygoAddedNanoUsd, snapshot.paygoCapNanoUsd)
    },
    payAct = snapshot.payAct,
    spend = spend(snapshot),
    terms = snapshot.termsVersion.takeIf { it.isNotEmpty() && snapshot.termsMayAccept }?.let {
        SearchTermsUi(
            version = it, text = snapshot.termsText, acceptedMillis = snapshot.termsAcceptedMillis, accepted = snapshot.searchAccepted,
            current = snapshot.searchCurrent, state = snapshot.acceptState, errorId = snapshot.acceptErrorId,
        )
    },
    redeem = RedeemUi(snapshot.redeemState, snapshot.redeemErrorId, snapshot.redeemedNanoUsd, snapshot.redeemedExpireMillis),
    activityRead = shown(snapshot.activityRead),
    charges = charges(snapshot, previous),
    creditRead = shown(snapshot.creditRead),
    credits = snapshot.creditList.toWindow(
        snapshot.creditList.rows(previous?.credits?.rows, snapshot.credits::get, ::credit),
        KitNewest.First,
        snapshot.version,
    ),
    refund = snapshot.refund.let {
        RefundUi(it.open, it.revision, it.amountNanoUsd, it.staysNanoUsd, it.afterNanoUsd.takeIf { _ -> it.afterKnown }, it.state, it.errorId)
    },
)

private fun credit(row: SidecarComputeCreditRow) = CreditUi(
    key = row.key, day = row.day, kind = row.kind, state = row.state, nanoUsd = row.amountNanoUsd, leftNanoUsd = row.leftNanoUsd,
    expireMillis = row.expireMillis, expiredNanoUsd = row.expiredNanoUsd, refundedNanoUsd = row.refundedNanoUsd,
    extendedDays = row.extendedDays.toInt(),
    refundBy = row.refundBy, refundUntilMillis = row.refundUntilMillis,
)

private fun spend(snapshot: SidecarComputeViewSnapshot) = SpendUi(
    read = shown(snapshot.spendRead),
    window = snapshot.window,
    dayCount = snapshot.spendDayCount.toInt(),
    startMillis = snapshot.windowStartMillis,
    endMillis = snapshot.windowEndMillis,
    firstChargeDay = snapshot.firstChargeDay,
    nanoUsd = snapshot.spendNanoUsd,
    refundedNanoUsd = snapshot.spendRefundedNanoUsd,
    savedNanoUsd = snapshot.savedNanoUsd,
    days = List(snapshot.days.len().toInt()) { i -> snapshot.days.get(i.toLong()).let { SpendDayUi(it.day, it.amountNanoUsd) } },
    services = List(snapshot.services.len().toInt()) { i ->
        snapshot.services.get(i.toLong()).let {
            ServiceUi(it.service, it.amountNanoUsd, it.refundedNanoUsd, it.modelCount.toInt(), it.searchCount)
        }
    },
    models = spendRows(snapshot.models),
    agentRead = shown(snapshot.agentRead),
    agents = spendRows(snapshot.agents),
    agentsRecentOnly = snapshot.agentsRecentOnly,
)

private fun spendRows(rows: SidecarComputeSpendRowList): List<SpendRowUi> = List(rows.len().toInt()) { i ->
    rows.get(i.toLong()).let { SpendRowUi(it.key, it.name, it.amountNanoUsd, it.cachedBasisPoints, it.cacheWriteTokens) }
}

private fun charges(snapshot: SidecarComputeViewSnapshot, previous: BalanceUi?): KitWindow<ChargeUi> {
    val list = snapshot.chargeList
    val rows = kitSpliced(
        previous?.charges?.rows.orEmpty(),
        list.reset,
        List(list.edits.len().toInt()) { i ->
            list.edits.get(i.toLong()).let { KitEdit(it.start.toInt(), it.removed.toInt(), it.added.toInt()) }
        },
    ) { i ->
        snapshot.charges.get(i.toLong()).let {
            ChargeUi(
                key = it.key, day = it.day, startMillis = it.startMillis, service = it.service, nanoUsd = it.amountNanoUsd,
                modelName = it.modelName, agentName = it.agentName, memberName = it.memberName, enclaveName = it.enclaveName,
                providerName = it.providerName, searchCount = it.searchCount, overrunNanoUsd = it.overrunNanoUsd, askedModel = it.askedModel,
            )
        }
    }
    return KitWindow(rows, KitNewest.First, kitMore(list.hasOlder, list.older), kitMore(list.hasNewer, list.newer), snapshot.version)
}

private fun shown(read: SidecarReadState): KitShown = kitShown(read.state, read.stale, read.canRetry)
