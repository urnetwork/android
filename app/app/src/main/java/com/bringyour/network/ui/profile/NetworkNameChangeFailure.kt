package com.bringyour.network.ui.profile

import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import com.bringyour.network.ui.shared.models.apiFailureCommonLineRes

/*
 * Changing or claiming the network name in Profile showed the call's own
 * error when it failed: Go's words offline ("Post ...: dial tcp ..."), a 5xx
 * body, and English fallbacks in every language. Owner 2026-12-15, decision
 * 5: no raw error text is shown; a failed call gets the app's own line by the
 * sdk's kind of its error (Sdk.apiErrorKindFor), and only a refusal the
 * server worded (such as a name that is taken) may show its words.
 *
 * change-name and claim-name are not keyed: a rename to the name held is
 * answered as done, so a new attempt is always safe and an unknown outcome
 * reads as the screen's own line.
 */

/**
 * The line for a failed change-name or claim-name call (Profile). [err] is
 * the call's own error, as the sdk handed it over, and is never shown: its
 * kind picks the line ([failed] for most). [refusal] is the result error's
 * message, null for none: the server's words, or [failed] when it has none.
 * [failed] is the screen's own line. `stringOf` reads a string resource and
 * `classifier` is the sdk's; tests pass their own.
 */
internal fun networkNameChangeFailureText(
    err: Exception?,
    refusal: String?,
    failed: String,
    stringOf: (Int) -> String,
    classifier: ApiErrorClassifier = ApiErrorClassifier.sdk,
): String {
    if (err != null) {
        return apiFailureCommonLineRes(classifier.classify(err))?.let(stringOf) ?: failed
    }
    return refusal?.trim()?.ifEmpty { null } ?: failed
}
