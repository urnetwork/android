package com.bringyour.network.ui.profile

import com.bringyour.network.ui.shared.models.ApiErrorClassifier

/**
 * The line for a failed change-name or claim-name call (Profile). [err] is
 * the call's own error, as the sdk handed it over; [refusal] the result
 * error's message, null for none; [failed] the screen's own line for the
 * change. `stringOf` reads a string resource and `classifier` is the sdk's;
 * tests pass their own.
 */
internal fun networkNameChangeFailureText(
    err: Exception?,
    refusal: String?,
    failed: String,
    @Suppress("UNUSED_PARAMETER") stringOf: (Int) -> String,
    @Suppress("UNUSED_PARAMETER") classifier: ApiErrorClassifier = ApiErrorClassifier.sdk,
): String = if (err != null) err.message ?: failed else refusal ?: failed
