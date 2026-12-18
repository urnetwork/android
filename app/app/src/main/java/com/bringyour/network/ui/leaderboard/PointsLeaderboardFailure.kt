package com.bringyour.network.ui.leaderboard

import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import com.bringyour.network.ui.shared.models.apiFailureCommonLineRes

/*
 * The points leaderboard showed the call's own error when a request failed:
 * the list footer the controller's error text (Go's words offline, a 5xx
 * body), and a failed "show my network name" change or emoji tag save the
 * call's text, or English such as "Device or API is null", in every
 * language. Owner 2026-12-15, decision 5: no raw error text is shown; a
 * failed call gets the app's own line by the sdk's kind of its error
 * (Sdk.apiErrorKindFor), and only a refusal the server worded may show its
 * words.
 *
 * The list's controller keeps only its error's text, so the list says it
 * couldn't load whatever the error. SetPublic and SetEmojiTag are not keyed:
 * each sets a state, so another attempt is safe and an unknown outcome reads
 * as the screen's own line.
 */

/**
 * The points list's line for the controller's last request error
 * ([controllerError], "" for none, never shown): [loadFailed], the screen's
 * own line; "" when the last page landed.
 */
internal fun pointsLeaderboardLoadErrorText(controllerError: String, loadFailed: String): String =
    if (controllerError.isEmpty()) "" else loadFailed

/**
 * The line for a failed "show my network name" change or emoji tag save
 * (the controller's SetPublic and SetEmojiTag). [err] is the call's own
 * error, as the sdk handed it over, and is never shown: its kind picks the
 * line ([failed] for most). [refusal] is the result error's message, null for
 * none: the server's words, or [failed] when it has none. [failed] is the
 * screen's own line. `stringOf` reads a string resource and `classifier` is
 * the sdk's; tests pass their own.
 */
internal fun pointsLeaderboardChangeFailureText(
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
