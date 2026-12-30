package com.bringyour.network.ui.login

import android.content.Context
import android.util.Log
import com.bringyour.network.ui.connection_region.CantReachPrompt
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.sdk.AuthCodeLoginArgs
import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.components.rememberFoldSafeSheetState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.LoginRequest
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.InkOnBright
import kotlinx.coroutines.launch

// the requester's lines keep the tag they logged under in the view model
private const val TAG = "AuthCodeLoginSheetViewModel"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthCodeLoginSheet(
    isPresenting: Boolean,
    setIsPresenting: (Boolean) -> Unit,
    onLogin: (LoginRequest, String) -> Unit, // network jwt
    viewModel: AuthCodeLoginSheetViewModel = hiltViewModel()
) {
    val sheetState = rememberFoldSafeSheetState()

    LaunchedEffect(isPresenting) {
        if (!isPresenting) {
            viewModel.clearAuthCode()
        }
    }

    val context = LocalContext.current

    AuthCodeLoginSheet(
        isPresenting = isPresenting,
        setIsPresenting = setIsPresenting,
        authCode = viewModel.authCode,
        setAuthCode = viewModel.setAuthCode,
        authCodeLogin = { requester, onError, onSuccess ->
            viewModel.authCodeLogin(
                requester,
                { line ->
                    viewModel.setAuthCodeLoginLine(line ?: AuthCodeLoginLine.Generic)
                    onError(line)
                },
                onSuccess
            )
        },
        authCodeLoginLoading = viewModel.isLoading,
        authCodeLoginError = viewModel.authCodeLoginLine?.let { authCodeLoginLineText(context, it) },
        sheetState = sheetState,
        onLogin = onLogin
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthCodeLoginSheet(
    isPresenting: Boolean,
    setIsPresenting: (Boolean) -> Unit,
    authCode: TextFieldValue,
    setAuthCode: (TextFieldValue) -> Unit,
    authCodeLogin: AuthCodeLoginFunction,
    authCodeLoginLoading: Boolean,
    authCodeLoginError: String?,
    sheetState: SheetState,
    onLogin: (LoginRequest, String) -> Unit, // network jwt
) {

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val application = context.applicationContext as? MainApplication

    if (isPresenting) {

        FoldSafeModalBottomSheet(
            onDismissRequest = {
                setIsPresenting(false)
            },
            sheetState = sheetState,
        ) {

            Column(
                modifier = Modifier
                    .padding(KitSpace.l)
            ) {

                Text(
                    stringResource(id = R.string.auth_code_login_sheet_header),
                    style = MaterialTheme.typography.headlineSmall,
                )

                Text(
                    stringResource(id = R.string.step_into_the_internet),
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextMuted
                )

                Spacer(modifier = Modifier.height(KitSpace.xxl))

                URTextInput(
                    value = authCode,
                    onValueChange = {setAuthCode(it)},
                    label = stringResource(id = R.string.authentication_code),
                    placeholder = stringResource(id = R.string.authentication_code_input_placeholder),
                    isPassword = true,
                    enabled = !authCodeLoginLoading
                )

                Spacer(modifier = Modifier.height(KitSpace.xxl))

                URButton(
                    onClick = {
                        val request = application?.beginLoginRequest() ?: return@URButton
                        authCodeLogin(
                            authCodeLoginRequester(request),
                            {},
                            { result ->
                                application.dispatchLoginResult(request) {
                                    onLogin(request, result.jwt)
                                    scope.launch {
                                        if (!application.ownsLoginRequest(request)) return@launch
                                        sheetState.hide()
                                        if (application.ownsLoginRequest(request) && !sheetState.isVisible) {
                                            setIsPresenting(false)
                                        }
                                    }
                                }
                            }
                        )

                    },
                    borderColor = if (authCode.text.isNotEmpty()) InkOnBright else TextMuted,
                    enabled = authCode.text.isNotEmpty() && !authCodeLoginLoading,
                    isProcessing = authCodeLoginLoading
                ) { buttonTextStyle ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            stringResource(id = R.string.launch),
                            style = buttonTextStyle,
                            color = if (authCode.text.isNotEmpty()) InkOnBright else TextMuted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(KitSpace.s))
                URInlineErrorText(authCodeLoginError)

                Spacer(modifier = Modifier.height(KitSpace.l))

            }

        }

    }
}

@Preview
@Composable
private fun AuthCodeLoginSheetPreview() {
    URNetworkTheme {

        Scaffold { innerPadding ->

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {

                AuthCodeLoginSheet(
                    isPresenting = true,
                    setIsPresenting = {},
                    onLogin = { _, _ -> }
                )
            }
        }
    }
}

/** The code sign-in on the request's api, read off the sdk's objects where its answer arrives. */
private fun authCodeLoginRequester(request: LoginRequest) = AuthCodeLoginRequester { authCode, done ->
    val args = AuthCodeLoginArgs()
    args.authCode = authCode
    request.api.authCodeLogin(args) { result, error ->
        val loginJwt = if (error == null && result?.error == null) {
            result?.jwt?.takeIf(String::isNotEmpty)
        } else {
            null
        }
        done(
            when {
                loginJwt != null && result != null -> AuthCodeLoginAnswer.SignedIn(result)
                error != null -> {
                    CantReachPrompt.shared.report(error)
                    Log.i(TAG, "authCodeLogin err: ${error.message}")
                    AuthCodeLoginAnswer.CallFailed(error)
                }
                result?.error != null -> {
                    Log.i(TAG, "authCodeLogin result.err: ${result.error.message}")
                    AuthCodeLoginAnswer.Refused(result.error.code, result.error.message)
                }
                else -> AuthCodeLoginAnswer.NoAnswer
            }
        )
    }
    true
}

/** The code sign-in sheet's line in this app's words, never a call's own text. */
internal fun authCodeLoginLineText(context: Context, line: AuthCodeLoginLine): String = when (line) {
    // never the call's own error (Sdk.signInErrorText)
    is AuthCodeLoginLine.CallFailed -> signInFailureMessage(context, line.error, null, null, context.getString(R.string.auth_code_error))
    is AuthCodeLoginLine.Refused -> signInFailureMessage(context, null, line.code, line.message, context.getString(R.string.auth_code_error))
    AuthCodeLoginLine.Generic -> context.getString(R.string.auth_code_error)
    AuthCodeLoginLine.OutcomeUnknown -> context.getString(R.string.auth_code_outcome_unknown)
    AuthCodeLoginLine.Busy -> context.getString(R.string.api_error_busy)
}
