package com.bringyour.network.ui.login

import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import com.bringyour.network.ui.shared.models.ApiFailure
import com.bringyour.network.ui.shared.models.apiFailureCommonLineRes

/**
 * The words a sign-in screen shows when this device's client call
 * (authNetworkClient) failed (LoginClientCompletion.Failed.message for
 * auth-client-request-failed), by the sdk's kind of the call's own error,
 * whose text is never shown (android audit AND-1). [text] reads a string
 * resource.
 */
internal fun authClientCallFailureWords(
    err: Exception,
    classifier: ApiErrorClassifier,
    text: (Int) -> String,
): String = text(authClientCallFailureRes(classifier.classify(err)))

/**
 * The line for a client call that failed: couldn't confirm for an unknown
 * outcome (a client may have been made; a new sign-in makes its own), busy or
 * sign in again, else the client step's own line.
 */
@StringRes
internal fun authClientCallFailureRes(failure: ApiFailure?): Int = when {
    failure?.outcomeUnknown == true -> R.string.login_client_outcome_unknown
    else -> apiFailureCommonLineRes(failure) ?: R.string.login_client_error
}
