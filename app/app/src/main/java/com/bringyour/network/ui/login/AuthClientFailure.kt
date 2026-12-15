package com.bringyour.network.ui.login

import com.bringyour.network.ui.shared.models.ApiErrorClassifier

/**
 * The words a sign-in screen shows when this device's client call
 * (authNetworkClient) failed (LoginClientCompletion.Failed.message for
 * auth-client-request-failed), from the call's own error. [text] reads a
 * string resource.
 */
internal fun authClientCallFailureWords(
    err: Exception,
    classifier: ApiErrorClassifier,
    text: (Int) -> String,
): String? = err.message
