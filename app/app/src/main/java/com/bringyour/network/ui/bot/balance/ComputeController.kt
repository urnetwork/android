package com.bringyour.network.ui.bot.balance

/*
 * T7's seam over the sdk's Compute() (DESIGN-UI T7, DESIGN-COMPUTE §9, §15.4):
 * what the screen reads and does, in the app's own types, so the state
 * machine and its tests load nothing of the sdk.
 */

/** A read or an act of Compute()'s. */
internal sealed interface ComputeRead<out T> {
    data class Ok<T>(val value: T) : ComputeRead<T>

    // the api refused it, with its code (as card_required or code_unknown)
    data class Refused(val code: String) : ComputeRead<Nothing>

    // anything else, or a read the member's enrollment no longer vouches for
    data class Failed(val message: String) : ComputeRead<Nothing>
}

/** §9.7's states of the network's compute account. */
internal enum class ComputeAccountState { ACTIVE, LOW, GRACE, SUSPENDED, CLOSED, UNKNOWN }

/** §9.8's threshold mode: P credits when the balance falls under T, at most L a month. */
internal data class ComputeThreshold(
    val on: Boolean,
    val belowNanoUsd: Long,
    val packCredits: Long,
    val monthLimitNanoUsd: Long,
    // why it turned itself off: authentication_required, failed or payer_left; "" for none
    val offReason: String,
) {
    /** The amounts in force: the network's own, or the ledger's defaults where it set none. */
    fun amounts() = ComputeThresholdAmounts(belowNanoUsd = belowNanoUsd, packCredits = packCredits, monthLimitNanoUsd = monthLimitNanoUsd)
}

/** The threshold mode's T, P and L (§9.8): top up P credits when the balance falls under T, at most L a month. */
internal data class ComputeThresholdAmounts(
    val belowNanoUsd: Long,
    val packCredits: Long,
    val monthLimitNanoUsd: Long,
)

/** Where a monthly plan is billed (§9.4's markets): only Stripe's is changed here, a store's in the store. */
internal enum class ComputeMarket { STRIPE, APP_STORE, GOOGLE_PLAY, OTHER }

/** §9.8's monthly plan: M credits a month, billed through market. */
internal data class ComputeMonthly(val on: Boolean, val credits: Long, val market: ComputeMarket = ComputeMarket.STRIPE)

/** The SDK's countdown and choices for an eligible billing contact (§48.11). */
internal data class ComputeStorageWarning(val deleteTimeMs: Long, val daysLeft: Int, val addCredit: Boolean) {
    /** The rounded-up count changes one full day before each subsequent boundary, ending at deletion. */
    fun refreshDelayMillis(nowMs: Long): Long {
        if (daysLeft <= 0 || nowMs >= deleteTimeMs) return 0L
        val day = java.util.concurrent.TimeUnit.DAYS.toMillis(1)
        return (deleteTimeMs - nowMs - (daysLeft - 1) * day).coerceIn(0L, day)
    }
}

/** The network's balance as the person may see it (§9.7, §9.10). */
internal data class ComputeAccount(
    val balanceNanoUsd: Long,
    val availableNanoUsd: Long,
    val heldNanoUsd: Long,
    val promoNanoUsd: Long,
    val state: ComputeAccountState,
    val threshold: ComputeThreshold?,
    val monthly: ComputeMonthly?,
    // the person may buy, redeem and change auto-renew (an Owner or a Billing admin)
    val mayBuy: Boolean,
    val salesOpen: Boolean,
    val atRiskEnclaveCount: Int,
    val storageWarning: ComputeStorageWarning? = null,
)

/** One product Packs offers: a pack of credits, or a monthly plan of them. */
internal data class ComputePack(val credits: Long, val monthly: Boolean)

/** A purchase through Stripe Checkout (§9.5): a pack, or a monthly plan, with auto-renew turned on in the same act. */
internal sealed interface ComputeCheckoutRequest {
    // a pack of credits; threshold turns the threshold mode on with the card paid with, at amounts, or at the
    // ledger's defaults where it names none: the card's saving sets them, so the network's own are carried
    data class Pack(
        val credits: Long,
        val threshold: Boolean,
        val amounts: ComputeThresholdAmounts? = null,
    ) : ComputeCheckoutRequest

    data class Monthly(val credits: Long) : ComputeCheckoutRequest
}

/** A redeemed promotion code (§9.11): its credit and when it lapses, as the api wrote the time. */
internal data class ComputeRedemption(val creditNanoUsd: Long, val expireTime: String)

/** One figure of the spend view (§9.13): net of refunds, with the refunds apart. */
internal data class ComputeFigures(
    val amountNanoUsd: Long = 0,
    val refundedNanoUsd: Long = 0,
    val count: Long = 0,
    val searches: Long = 0,
    val input: Long = 0,
    val cached: Long = 0,
    val writes: Long = 0,
) {
    operator fun plus(other: ComputeFigures) = ComputeFigures(
        amountNanoUsd = amountNanoUsd + other.amountNanoUsd,
        refundedNanoUsd = refundedNanoUsd + other.refundedNanoUsd,
        count = count + other.count,
        searches = searches + other.searches,
        input = input + other.input,
        cached = cached + other.cached,
        writes = writes + other.writes,
    )
}

/** What a spend row is named by on this device (§9.13): its words, and whether they are known at all. */
internal data class ComputeRowName(val text: String, val known: Boolean)

/** One row of a line's breakdown: its total (none for an agent's) and each of the window's days. */
internal data class ComputeSpendRow(
    val name: ComputeRowName,
    // the row's key, by the view's dimension: a model's catalog id, an agent's id; "" for none
    val key: String,
    val total: ComputeFigures?,
    val days: List<ComputeFigures>,
)

/** The services a charge counts to (§9.13). */
internal enum class ComputeService { INFERENCE, ENCLAVES, WEB_SEARCH, ADJUSTMENTS, OTHER }

/** One charge kind's line: since the first charge, each of the window's days, its rows. */
internal data class ComputeSpendLine(
    val service: ComputeService,
    val total: ComputeFigures,
    val days: List<ComputeFigures>,
    val rows: List<ComputeSpendRow>,
)

/** §9.13's spend view, broken down by one dimension. */
internal data class ComputeSpend(
    // the window's UTC days (YYYY-MM-DD), oldest first, the last today so far
    val days: List<String>,
    // the totals' since, "" before any charge
    val firstChargeDay: String,
    val heldNanoUsd: Long,
    val lines: List<ComputeSpendLine>,
    val localRecentSaving: Long? = null,
)

/** Who accepted the web search clause, at which version and when. */
internal data class ComputeTermsAcceptance(val version: Long, val memberId: String, val acceptTime: String)

/** The compute terms and the web search clause (§21.9). */
internal data class ComputeTerms(
    // the clause as published: its version and its whole text; null while none is
    val clauseVersion: Long?,
    val clauseText: String,
    // the clause's acceptances, the latest first
    val accepted: List<ComputeTermsAcceptance>,
    // the person may accept for the network (an Owner or an Admin)
    val mayAccept: Boolean,
    // some version was accepted, and whether it is the current one
    val searchAccepted: Boolean,
    val searchCurrent: Boolean,
)

/**
 * Compute() for T7. Each call answers on a worker thread, once; nothing of a
 * code or a url is logged.
 */
internal interface ComputeController {
    fun balance(answer: (ComputeRead<ComputeAccount>) -> Unit)

    /** The spend view by "model" or "agent". */
    fun spend(by: String, answer: (ComputeRead<ComputeSpend>) -> Unit)

    fun terms(answer: (ComputeRead<ComputeTerms>) -> Unit)

    /** What Stripe sells, only where the person may buy and sales are open. */
    fun packs(answer: (ComputeRead<List<ComputePack>>) -> Unit)

    /** Stripe Checkout's url for request. */
    fun checkout(request: ComputeCheckoutRequest, answer: (ComputeRead<String>) -> Unit)

    fun redeem(code: String, answer: (ComputeRead<ComputeRedemption>) -> Unit)

    /** Accepts the web search clause at the version shown. */
    fun acceptTerms(version: Long, answer: (ComputeRead<Unit>) -> Unit)

    fun close()
}

/** Only a controller that implements the old recurring contract offers its actions. */
internal interface ComputeRecurringController : ComputeController {
    /** Turns the threshold mode on or off at its amounts as they stand. */
    fun setThreshold(on: Boolean, answer: (ComputeRead<Unit>) -> Unit)

    /**
     * Turns the threshold mode on at amounts, or changes them while it is on:
     * only its card's holder may (refused card_required otherwise), within the
     * ledger's bounds (refused bad_request otherwise).
     */
    fun setThresholdAmounts(amounts: ComputeThresholdAmounts, answer: (ComputeRead<Unit>) -> Unit)

    /** Turns the monthly plan off. */
    fun stopMonthly(answer: (ComputeRead<Unit>) -> Unit)
}
