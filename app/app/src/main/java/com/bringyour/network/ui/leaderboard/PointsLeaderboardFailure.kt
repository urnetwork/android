package com.bringyour.network.ui.leaderboard

import com.bringyour.network.ui.shared.models.ApiErrorClassifier

/**
 * The points list's line for the controller's last request error
 * ([controllerError], "" for none); "" when the last page landed. [loadFailed]
 * is the screen's own line.
 */
internal fun pointsLeaderboardLoadErrorText(
    controllerError: String,
    @Suppress("UNUSED_PARAMETER") loadFailed: String,
): String = controllerError

/**
 * The line for a failed "show my network name" change or emoji tag save
 * (the controller's SetPublic and SetEmojiTag). [err] is the call's own
 * error, as the sdk handed it over; [refusal] the result error's message,
 * null for none; [failed] the screen's own line. `stringOf` reads a string
 * resource and `classifier` is the sdk's; tests pass their own.
 */
internal fun pointsLeaderboardChangeFailureText(
    err: Exception?,
    refusal: String?,
    failed: String,
    @Suppress("UNUSED_PARAMETER") stringOf: (Int) -> String,
    @Suppress("UNUSED_PARAMETER") classifier: ApiErrorClassifier = ApiErrorClassifier.sdk,
): String = if (err != null) err.message ?: failed else refusal ?: failed
