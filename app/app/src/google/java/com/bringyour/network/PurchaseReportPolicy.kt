package com.bringyour.network

import com.bringyour.sdk.Sdk
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The platform-free half of the Play purchase report (UPGRADE.md N1): the
 * report-until-terminal loop, and the app's names for the sdk's decisions.
 * PurchaseReporter binds it to SharedPreferences, the SDK verify call and the SDK
 * backoff; the unit tests bind it to fakes.
 *
 * Which purchases still need a report, and what an answer means, are the sdk's
 * rules (Sdk.playPurchaseReportAction, Sdk.playPurchaseReportOutcome): a token is
 * reported until the server answers a terminal status at least once, and that
 * answer is remembered per token (the reported-terminal flag) with the sdk's
 * PurchaseReportGeneration it was given under. The flag, not Play's acknowledged
 * bit, decides whether the server has seen a token: purchases acknowledged by
 * builds that predate the report path carry no flag, so the first reconcile after
 * the update reports them once -- the one-time legacy sweep. When the generation
 * moves, the server credits what it refused before, and the sdk reports such a
 * token once more: a purchase without an account id answered invalid before the
 * server bound those to the signed-in network (owner 2026-12-08, "Yes, bind via
 * signed-in app").
 */
internal object PurchaseReportPolicy {

    enum class Action {
        /** Not a completed purchase, or already reported to a terminal answer. */
        None,

        /** Unacknowledged: report until terminal, then acknowledge. */
        ReportAndAcknowledge,

        /**
         * Already acknowledged but never reported to a terminal answer (a legacy
         * purchase, or a crash between acknowledge and clear), or answered under
         * rules the server no longer applies: report only.
         */
        Report,
    }

    /** The app's name for the sdk's action (Sdk.playPurchaseReportAction). */
    fun actionOf(sdkAction: String): Action = when (sdkAction) {
        Sdk.PlayPurchaseReportActionReportAndAcknowledge -> Action.ReportAndAcknowledge
        Sdk.PlayPurchaseReportActionReport -> Action.Report
        else -> Action.None
    }

    /** What a terminal (or missing) report answer means for the user. */
    enum class Outcome {
        /** credited / already_credited: this network has the purchase. */
        Credited,

        /**
         * The purchase belongs to a different network than the session's: linked to
         * it, or (without an account id) bound to it, which the server never moves.
         */
        WrongNetwork,

        /** The server will never credit this purchase: surfaced as an error. */
        Invalid,

        /**
         * `invalid` for a purchase with no obfuscated account id (bought outside the
         * app's billing flow: the Play Store's own pages, a promo code). The server
         * binds such a purchase to the reporting network and credits it, so it
         * answers invalid only for one it credits to no network (its paid time is
         * over, or a product it does not sell): acknowledged (it is real), never
         * surfaced as an error.
         */
        NotThisNetwork,

        /** No terminal answer this session; the daily worker carries it. */
        Deferred,
    }

    /** The app's name for the sdk's outcome (Sdk.playPurchaseReportOutcome). */
    fun outcomeOf(sdkOutcome: String): Outcome = when (sdkOutcome) {
        Sdk.PurchaseReportOutcomeCredited -> Outcome.Credited
        Sdk.PurchaseReportOutcomeWrongNetwork -> Outcome.WrongNetwork
        Sdk.PurchaseReportOutcomeInvalid -> Outcome.Invalid
        Sdk.PurchaseReportOutcomeNotThisNetwork -> Outcome.NotThisNetwork
        else -> Outcome.Deferred
    }

    /** What "Restore purchases" (PurchaseRestorer) found, for the line it shows. */
    enum class RestoreOutcome {
        /** This network has a purchase: the plan follows. */
        Restored,

        /** The purchase belongs to a different network. */
        WrongNetwork,

        /**
         * The purchase is on a guest account with no sign-in that was used in the last
         * 30 days: once nobody uses it any more, a restore from the day the server
         * named on moves it here.
         */
        UsedLately,

        /** The server will never credit the purchase. */
        Unverified,

        /** Play has not completed the purchase yet. */
        AwaitingApproval,

        /** Play could not be read, or the server gave no terminal answer yet. */
        Failed,

        /** Nothing to restore. */
        NoneFound,
    }

    /** How long a restore waits for one answer of Play's. */
    const val RESTORE_PLAY_ANSWER_MILLIS = 20_000L

    /**
     * Play's answer to a restore, or null when it gives none in time. Play can leave a
     * connection unanswered, and the row takes no tap while a restore runs.
     */
    suspend fun <T : Any> restorePlayAnswer(
        timeoutMillis: Long = RESTORE_PLAY_ANSWER_MILLIS,
        ask: suspend () -> T,
    ): T? = withTimeoutOrNull(timeoutMillis) { ask() }

    /** A restore's outcome, with the day to try again when it is UsedLately. */
    data class Restore(val outcome: RestoreOutcome, val retryDayMillis: Long = 0L)

    /**
     * The one line for all the purchases a restore reported: the best news first,
     * in the order of the apple app's restore. `retryDayMillis` is the day a refused
     * restore can succeed (Sdk.purchaseRestoreRetryDayMillis), 0 for none.
     */
    fun restoreOutcomeOf(outcomes: List<Outcome>, hasPending: Boolean, retryDayMillis: Long = 0L): RestoreOutcome = when {
        Outcome.Credited in outcomes -> RestoreOutcome.Restored
        0L < retryDayMillis -> RestoreOutcome.UsedLately
        Outcome.WrongNetwork in outcomes -> RestoreOutcome.WrongNetwork
        Outcome.Deferred in outcomes -> RestoreOutcome.Failed
        Outcome.Invalid in outcomes -> RestoreOutcome.Unverified
        hasPending -> RestoreOutcome.AwaitingApproval
        else -> RestoreOutcome.NoneFound
    }

    /** Durable per-token report state. */
    interface Store {
        fun persist(productId: String, purchaseToken: String)
        fun bumpAttempts(purchaseToken: String)
        fun markReportedTerminal(purchaseToken: String, status: String)
    }

    /**
     * Persists the proof, then reports it until a terminal answer, bounded to
     * `maxAttempts` reports. Returns the terminal status (and flags the token), or
     * null when the attempts ran out -- the proof stays persisted for the worker.
     * A null `verifyOnce` answer is a transport failure.
     */
    suspend fun reportUntilTerminal(
        store: Store,
        productId: String,
        purchaseToken: String,
        maxAttempts: Int,
        verifyOnce: suspend () -> String?,
        isTerminal: (String) -> Boolean,
        backoffMillis: (Int) -> Long,
    ): String? {
        store.persist(productId, purchaseToken)

        var attempts = 0
        while (true) {
            val status = verifyOnce()
            if (status != null && isTerminal(status)) {
                store.markReportedTerminal(purchaseToken, status)
                return status
            }
            store.bumpAttempts(purchaseToken)
            attempts += 1
            if (maxAttempts <= attempts) {
                return null
            }
            delay(backoffMillis(attempts - 1))
        }
    }
}
