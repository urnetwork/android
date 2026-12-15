package com.bringyour.network.ui.settings

import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import com.bringyour.sdk.Sdk

/**
 * A failed add or remove of a sign-in method (Settings, and a guest's
 * conversion): the line to show, and whether the account's sign-in methods
 * are read again because the change may have happened.
 */
internal data class SignInMethodFailure(val text: String, val recheck: Boolean = false)

/**
 * The line for a failed add-auth or remove-auth call. [err] is the call's own
 * error, as the sdk handed it over; [refusal] the result error's message,
 * null for none; [failed] the screen's own line for the change. `stringOf`
 * reads a string resource, `classifier` and `refusalTextOf` are the sdk's;
 * tests pass their own.
 */
internal fun signInMethodFailure(
    err: Exception?,
    refusal: String?,
    failed: String,
    @Suppress("UNUSED_PARAMETER") stringOf: (Int) -> String,
    @Suppress("UNUSED_PARAMETER") classifier: ApiErrorClassifier = ApiErrorClassifier.sdk,
    @Suppress("UNUSED_PARAMETER") refusalTextOf: (String) -> String = { text -> Sdk.signInRefusalText(text) },
): SignInMethodFailure = SignInMethodFailure(
    if (err != null) err.message ?: failed else refusal ?: failed
)
