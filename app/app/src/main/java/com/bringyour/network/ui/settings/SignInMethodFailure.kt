package com.bringyour.network.ui.settings

import com.bringyour.network.R
import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import com.bringyour.network.ui.shared.models.apiFailureCommonLineRes
import com.bringyour.sdk.Sdk

/*
 * Adding or removing a sign-in method showed the call's own error when it
 * failed: Go's words offline ("Post ...: dial tcp ..."), a 5xx body, or an
 * idempotency answer's body. Owner 2026-12-15, decision 5: no raw error text
 * is shown; a failed call gets the app's own line by the sdk's kind of its
 * error (Sdk.apiErrorKindFor), and only a refusal the server worded may show
 * its words.
 *
 * add-auth and remove-auth are not keyed in the sdk today, so their errors
 * are never outcome_unknown or in_progress. If they become keyed, those
 * kinds say the change couldn't be confirmed and read the list again, where
 * the line asks the person to look.
 */

/**
 * A failed add or remove of a sign-in method (Settings, and a guest's
 * conversion): the line to show, and whether the account's sign-in methods
 * are read again because the change may have happened.
 */
internal data class SignInMethodFailure(val text: String, val recheck: Boolean = false)

/**
 * The line for a failed add-auth or remove-auth call. [err] is the call's own
 * error, as the sdk handed it over, and is never shown: its kind picks the
 * line ([failed] for most). [refusal] is the result error's message, null for
 * none: the server's words, unless it is empty or a bare code
 * (Sdk.signInRefusalText), when [failed] shows. [failed] is the screen's own
 * line for the change. `stringOf` reads a string resource, `classifier` and
 * `refusalTextOf` are the sdk's; tests pass their own.
 */
internal fun signInMethodFailure(
    err: Exception?,
    refusal: String?,
    failed: String,
    stringOf: (Int) -> String,
    classifier: ApiErrorClassifier = ApiErrorClassifier.sdk,
    refusalTextOf: (String) -> String = { text -> Sdk.signInRefusalText(text) },
): SignInMethodFailure {
    if (err != null) {
        val failure = classifier.classify(err)
        if (failure?.outcomeUnknown == true) {
            return SignInMethodFailure(stringOf(R.string.sign_in_method_outcome_unknown), recheck = true)
        }
        return SignInMethodFailure(apiFailureCommonLineRes(failure)?.let(stringOf) ?: failed)
    }
    return SignInMethodFailure(refusal?.let(refusalTextOf)?.ifEmpty { null } ?: failed)
}
