package com.bringyour.network.ui.login

import android.content.Context
import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import com.bringyour.sdk.Sdk

// A refused sign-in's line, on the sign-in screen, the sign-up and in Add a
// sign-in method, for every single sign-on provider (owner, 2026-12-06,
// Question 90: refuse with a clear message). The api says why it refused in a
// sentence the person can act on, such as X's refusal of an account without a
// confirmed email ("Your X account has no confirmed email address. Add one in
// X's settings and try again, or sign in another way."), so a screen shows
// the server's words, and its own generic line only when there are none: an
// empty message, or a bare protocol code such as invalid_request (sdk
// SignInRefusalText; BrowserSignInRefusalText for a Microsoft or X browser
// return, finishBrowserSignIn). A coded refusal keeps its own line: the
// session limit's (signInErrorMessage), and a Bittensor signature from another
// account at its screens.

/**
 * The server's words in a refusal's message (Sdk.SignInRefusalText), else
 * `fallback`, the screen's generic line. `refusalTextOf` is the sdk's; tests
 * pass their own.
 */
internal fun signInRefusalLine(
    message: String?,
    fallback: String,
    refusalTextOf: (message: String) -> String = { text -> Sdk.signInRefusalText(text) },
): String = refusalTextOf(message ?: "").ifEmpty { fallback }

/**
 * What a sign-in screen shows for a result's error (AuthLogin, NetworkCreate):
 * the session limit's line for its code, else [signInRefusalLine].
 */
internal fun signInRefusalMessage(context: Context, code: String?, message: String?, fallback: String): String =
    signInErrorMessage(context, code, null) ?: signInRefusalLine(message, fallback)

/**
 * What a sign-in screen shows for a failed sign-in call on every path (the
 * email-first discovery, password, code, recovery phrase, wallet, create
 * network, verify): the session limit's line for a result error's code, the
 * server's words by the sdk's rule, else the line for the call's failure by
 * its kind ([signInCallFailureLine]), null for none (the screen's own line).
 * [err] is the call's own error.
 */
internal fun signInFailureWords(context: Context, err: Exception?, code: String?, message: String?): String? =
    signInErrorMessage(context, code, null)
        ?: Sdk.signInErrorText(err?.let { it.message ?: it.toString() } ?: "", message ?: "").ifEmpty { null }
        ?: signInCallFailureLine(context, err)

/**
 * The line for a failed sign-in call by the sdk's kind of its error
 * (Sdk.signInFailureKindForError), whose text is never shown: too many tries
 * for the api's attempt limit or the edge's own (a 429), could not connect for
 * no answer, busy for a 503; null for any other failure, which keeps the
 * screen's own line. The api's attempt limit read "Something went wrong", so
 * a person tried again on every device and each try was refused and counted
 * again (support inbox 10236). No line tells whether an account exists.
 */
internal fun signInCallFailureLine(context: Context, err: Exception?): String? =
    err?.let { signInFailureKindLineRes(Sdk.signInFailureKindForError(it)) }?.let { context.getString(it) }

/** The string for a kind of Sdk.signInFailureKindForError, null for the screen's own line. */
@StringRes
internal fun signInFailureKindLineRes(kind: String): Int? = when (kind) {
    Sdk.SignInFailureKindTooManyTries -> R.string.account_too_many_tries
    Sdk.SignInFailureKindUnreachable -> R.string.site_payment_error_network
    Sdk.SignInFailureKindBusy -> R.string.api_error_busy
    else -> null
}

/**
 * The line for a failed verify, on the verify step and for a sign-in added to
 * the account (AddAuthMethodSheet), by the sdk's kind
 * (Sdk.verifyRefusalKindForError, owner 2026-12-08): the session limit's line,
 * the refused code's translated line ([codeRefused]), and for a code that was
 * not checked why (monitor alert 202, the lines ur.io's verify screen uses):
 * too many tries (a 429), no answer, or a busy server (a 503); else [failed].
 * Never the server's English, which every other step shows when it has words.
 */
internal fun verifyFailureMessage(context: Context, kind: String, failed: String, codeRefused: String): String =
    when (kind) {
        Sdk.VerifyRefusalKindSessionLimit -> signInErrorMessage(context, Sdk.SessionErrorCodeLimitReached, null) ?: failed
        Sdk.VerifyRefusalKindCode -> codeRefused
        Sdk.VerifyRefusalKindTooManyTries -> context.getString(R.string.account_too_many_tries)
        Sdk.VerifyRefusalKindUnreachable -> context.getString(R.string.site_payment_error_network)
        Sdk.VerifyRefusalKindBusy -> context.getString(R.string.api_error_busy)
        else -> failed
    }

/** [signInFailureWords], else [fallback], the screen's own line. */
internal fun signInFailureMessage(context: Context, err: Exception?, code: String?, message: String?, fallback: String): String =
    signInFailureWords(context, err, code, message) ?: fallback

/**
 * [proofLine] for a sign-in call whose outcome is unknown (the sdk's
 * outcome_unknown or in_progress, Sdk.apiErrorKindFor), else null, the
 * call's usual words. For a sign-in whose proof a retry can't send again: a
 * wallet's signature over a spent challenge, a single-use code the first copy
 * may have used (android audit AND-10). The line says to sign again or get a
 * new code, which starts that sign-in over. [err] is the call's own error,
 * as the sdk handed it over.
 */
internal fun signInUnknownOutcomeLine(
    err: Exception?,
    proofLine: String,
    classifier: ApiErrorClassifier = ApiErrorClassifier.sdk,
): String? = classifier.classify(err)?.takeIf { it.outcomeUnknown }?.let { proofLine }
