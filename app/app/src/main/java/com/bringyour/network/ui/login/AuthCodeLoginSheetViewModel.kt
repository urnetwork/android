package com.bringyour.network.ui.login

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import com.bringyour.sdk.AuthCodeLoginResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What authCodeLogin answered, read off the sdk's result where it arrived. */
sealed class AuthCodeLoginAnswer {
    // the code signed in: the result, with its network token
    data class SignedIn(val result: AuthCodeLoginResult) : AuthCodeLoginAnswer()

    // the server refused the code: its code and words
    data class Refused(val code: String?, val message: String?) : AuthCodeLoginAnswer()

    // the call failed: its own error, which only the classifier reads and no screen shows
    data class CallFailed(val error: Exception) : AuthCodeLoginAnswer()

    // an answer with nothing to act on
    object NoAnswer : AuthCodeLoginAnswer()
}

/**
 * The code sign-in's call (authCodeLogin) for [authCode], on the request's
 * api; [done] runs once, on any thread. False when no call could be made.
 */
fun interface AuthCodeLoginRequester {
    fun login(authCode: String, done: (AuthCodeLoginAnswer) -> Unit): Boolean
}

/** The code sign-in sheet's error line; the sheet words each with its strings. */
sealed class AuthCodeLoginLine {
    // a failed call, worded by the sdk's sign-in rule, which never shows the call's text
    data class CallFailed(val error: Exception) : AuthCodeLoginLine()

    // the server's refusal
    data class Refused(val code: String?, val message: String?) : AuthCodeLoginLine()

    // the screen's own line
    object Generic : AuthCodeLoginLine()

    // the sign-in may have used the code: a new code signs in
    object OutcomeUnknown : AuthCodeLoginLine()

    // the server is busy; nothing ran
    object Busy : AuthCodeLoginLine()
}

typealias AuthCodeLoginFunction = (
    requester: AuthCodeLoginRequester,
    onError: (AuthCodeLoginLine?) -> Unit,
    onSuccess: (AuthCodeLoginResult) -> Unit
) -> Unit

/**
 * The sign-in with an auth code sheet (AuthCodeLoginSheet): the code, its
 * sign-in, and the line for a sign-in that failed, which the sheet words.
 * Answers are handled on the main thread (viewModelScope).
 *
 * A sign-in whose outcome is unknown (the sdk's outcome_unknown or
 * in_progress) may have used the code: a single-use code is then refused as
 * used, and a multi-use one makes a second session (android audit AND-10).
 * So the sheet says it couldn't confirm the sign-in and clears the code for
 * a new one, rather than inviting the same code again.
 */
@HiltViewModel
class AuthCodeLoginSheetViewModel @Inject constructor(): ViewModel() {

    // the sdk's classifier of a call's error; tests set their own
    internal var classifier: ApiErrorClassifier = ApiErrorClassifier.sdk

    var authCode by mutableStateOf(TextFieldValue())
        private set

    val setAuthCode: (TextFieldValue) -> Unit = {
        authCode = it
        authCodeLoginLine = null
    }

    var isLoading by mutableStateOf(false)
        private set

    var authCodeLoginLine by mutableStateOf<AuthCodeLoginLine?>(null)
        private set

    val setAuthCodeLoginLine: (AuthCodeLoginLine?) -> Unit = { line ->
        authCodeLoginLine = line
    }

    fun clearAuthCode() {
        authCode = TextFieldValue()
        authCodeLoginLine = null
    }

    val authCodeLogin: AuthCodeLoginFunction = { requester, onErr, onSuccess ->

        if (!isLoading) {

            isLoading = true
            authCodeLoginLine = null

            val sent = requester.login(authCode.text) { answer ->
                if (answer is AuthCodeLoginAnswer.SignedIn) {
                    onSuccess(answer.result)
                    viewModelScope.launch { isLoading = false }
                    return@login
                }

                viewModelScope.launch {
                    val line = when (answer) {
                        is AuthCodeLoginAnswer.CallFailed -> {
                            val failure = classifier.classify(answer.error)
                            when {
                                failure?.outcomeUnknown == true -> AuthCodeLoginLine.OutcomeUnknown
                                failure?.retryShortly == true -> AuthCodeLoginLine.Busy
                                else -> AuthCodeLoginLine.CallFailed(answer.error)
                            }
                        }
                        is AuthCodeLoginAnswer.Refused -> AuthCodeLoginLine.Refused(answer.code, answer.message)
                        else -> null
                    }
                    if (line == AuthCodeLoginLine.OutcomeUnknown) {
                        // the code may be spent: a new one signs in
                        authCode = TextFieldValue()
                    }
                    if (line != null) {
                        authCodeLoginLine = line
                    }
                    onErr(line)
                    isLoading = false
                }
            }
            if (!sent) {
                isLoading = false
                onErr(null)
            }
        }

    }

}
