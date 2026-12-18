package com.bringyour.network.ui.shared.models

import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.sdk.Sdk

/*
 * An api call's failure, as the sdk classifies it (Sdk.apiErrorKindFor and
 * Sdk.apiErrorRetryAfterMillisFor; owner 2026-12-14: errors are classified
 * only through the sdk's ApiErrorKindFor, never by reading their text). A
 * keyed call (a POST with an idempotency key) that ends without a definitive
 * answer may or may not have taken effect, so a screen re-checks the state
 * before it says anything failed, and says it couldn't confirm when the state
 * can't tell. It never shows Go's or the server's text, and never words an
 * unknown outcome as a plain failure that invites a blind retry.
 *
 * The classifier reads the Go error the sdk handed over, so a call site passes
 * the callback's `err` as it was received ([ApiErrorClassifier.sdk]); an
 * exception rebuilt from its message reads as failed. The kinds are the sdk's
 * constants, which the compiler inlines, so the JVM tests run without the
 * native sdk and pass their own classifier.
 */

/** An api call's failure: its kind, one of Sdk.ApiErrorKind*, and the server's wait. */
data class ApiFailure(
    val kind: String,
    // milliseconds the server asked to wait before a new attempt (Retry-After), 0 for none
    val retryAfterMillis: Long = 0,
) {
    /** the call may or may not have taken effect: re-check before saying it failed */
    val outcomeUnknown: Boolean
        get() = kind == Sdk.ApiErrorKindOutcomeUnknown || kind == Sdk.ApiErrorKindInProgress

    /** the same, while its first copy may still be running: wait before a new attempt */
    val inProgress: Boolean
        get() = kind == Sdk.ApiErrorKindInProgress

    /** refused before anything was sent, for want of the network credential: nothing ran */
    val notSent: Boolean
        get() = kind == Sdk.ApiErrorKindNotSent

    /** the server could not take it now: nothing ran; wait, then a new attempt */
    val retryShortly: Boolean
        get() = kind == Sdk.ApiErrorKindRetryShortly

    companion object {
        /**
         * A failure of a kind the sdk reported apart from a call's error, such
         * as a re-check's ErrorKind; null for "", no failure.
         */
        fun ofKind(kind: String, retryAfterMillis: Long = 0): ApiFailure? =
            kind.takeIf { it.isNotEmpty() }?.let { ApiFailure(it, retryAfterMillis) }
    }
}

/** Classifies an api call's error; null for none. */
fun interface ApiErrorClassifier {
    fun classify(err: Exception?): ApiFailure?

    companion object {
        /** the sdk's classifier, which reads the Go error inside `err` */
        val sdk = ApiErrorClassifier { err ->
            err?.let {
                ApiFailure(
                    Sdk.apiErrorKindFor(it).ifEmpty { Sdk.ApiErrorKindFailed },
                    Sdk.apiErrorRetryAfterMillisFor(it),
                )
            }
        }
    }
}

/**
 * How long a screen holds a new attempt after [failure]: the server's wait for
 * a failure that asked for one, at least [inProgressMillis] while a first copy
 * may still run, else none.
 */
fun apiFailureHoldMillis(failure: ApiFailure?, inProgressMillis: Long = API_IN_PROGRESS_HOLD_MILLIS): Long = when {
    failure == null -> 0
    failure.inProgress -> maxOf(failure.retryAfterMillis, inProgressMillis)
    failure.retryShortly -> maxOf(failure.retryAfterMillis, API_RETRY_SHORTLY_HOLD_MILLIS)
    else -> 0
}

// a first copy that may still run gets a few seconds before a new attempt
const val API_IN_PROGRESS_HOLD_MILLIS = 5_000L

// a busy server asks for a second; a person's retry waits a little longer
const val API_RETRY_SHORTLY_HOLD_MILLIS = 3_000L

/**
 * The line a screen shows for a failure that has one of its own on every
 * screen: busy for retry_shortly, sign in again for not_sent; null for the
 * other kinds, which the screen words.
 */
@StringRes
fun apiFailureCommonLineRes(failure: ApiFailure?): Int? = when {
    failure == null -> null
    failure.retryShortly -> R.string.api_error_busy
    failure.notSent -> R.string.api_error_sign_in_again
    else -> null
}
