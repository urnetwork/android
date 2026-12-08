package com.bringyour.network.ui.login

import com.bringyour.network.ui.connection_region.CantReachPrompt
import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.R
import com.bringyour.network.TAG
import com.bringyour.sdk.Api
import com.bringyour.sdk.AuthCodeLoginArgs
import com.bringyour.sdk.AuthCodeLoginResult
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.launch
import javax.inject.Inject

typealias AuthCodeLoginFunction = (
    api: Api?,
    onError: (String?) -> Unit,
    onSuccess: (AuthCodeLoginResult) -> Unit
) -> Unit

@HiltViewModel
class AuthCodeLoginSheetViewModel @Inject constructor(
    // the refusal's message at the network's cap of active sessions
    @ApplicationContext private val context: Context,
): ViewModel() {

    var authCode by mutableStateOf(TextFieldValue())
        private set

    val setAuthCode: (TextFieldValue) -> Unit = {
        authCode = it
        authCodeLoginError = null
    }

    var isLoading by mutableStateOf(false)
        private set

    var authCodeLoginError by mutableStateOf<String?>(null)
        private set

    val setAuthCodeLoginError: (String?) -> Unit = { message ->
        authCodeLoginError = message
    }

    fun clearAuthCode() {
        authCode = TextFieldValue()
        authCodeLoginError = null
    }

    val authCodeLogin: AuthCodeLoginFunction = { api, onErr, onSuccess ->

        if (!isLoading) {

            isLoading = true
            authCodeLoginError = null

            val authCodeLoginArgs = AuthCodeLoginArgs()
            authCodeLoginArgs.authCode = authCode.text

            api?.authCodeLogin(authCodeLoginArgs) { result, error ->
                val loginJwt = if (error == null && result?.error == null) {
                    result?.jwt?.takeIf(String::isNotEmpty)
                } else {
                    null
                }
                if (loginJwt != null && result != null) {
                    onSuccess(result)
                    viewModelScope.launch { isLoading = false }
                    return@authCodeLogin
                }

                viewModelScope.launch {

                    if (error != null) {
                        CantReachPrompt.shared.report(error)
                        Log.i(TAG, "authCodeLogin err: ${error.message}")
                        // never the call's own error (Sdk.signInErrorText)
                        val errorMessage = signInFailureMessage(context, error, null, null, context.getString(R.string.auth_code_error))
                        authCodeLoginError = errorMessage
                        onErr(errorMessage)
                        isLoading = false
                        return@launch
                    }

                    if (result.error != null) {
                        Log.i(TAG, "authCodeLogin result.err: ${result.error.message}")
                        val errorMessage = signInFailureMessage(context, null, result.error.code, result.error.message, context.getString(R.string.auth_code_error))
                        authCodeLoginError = errorMessage
                        onErr(errorMessage)
                        isLoading = false
                        return@launch
                    }

                    onErr(null)
                    isLoading = false

                }
            } ?: run {
                Log.i(TAG, "authCodeLogin api not found")
                isLoading = false
                onErr(null)
            }
        }

    }

}
