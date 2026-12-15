package com.bringyour.network.ui.login

import com.bringyour.network.ui.connection_region.CantReachPrompt
import android.content.Context
import com.bringyour.sdk.Sdk
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.sdk.AuthLoginArgs
import com.bringyour.sdk.AuthLoginResult
import com.bringyour.sdk.NetworkSpace
import com.bringyour.network.DeviceManager
import com.bringyour.network.LoginRequest
import com.bringyour.network.MainApplication
import com.bringyour.network.NetworkSpaceManagerProvider
import com.bringyour.network.R
import com.bringyour.sdk.Api
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.WalletAuthArgs
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LoginViewModel @Inject constructor(
    deviceManager: DeviceManager,
    networkSpaceManagerProvider: NetworkSpaceManagerProvider
): ViewModel() {

    private var device: DeviceLocal? = null
    private var networkSpace: NetworkSpace? = null

    var userAuthInProgress by mutableStateOf(false)
        private set

    var googleAuthInProgress by mutableStateOf(false)
        private set

    var solanaAuthInProgress by mutableStateOf(false)
        private set

    var ethOsAuthInProgress by mutableStateOf(false)
        private set

    var bittensorAuthInProgress by mutableStateOf(false)
        private set

    // the ur.io sso bridge round trip for Apple is in the browser
    var appleAuthInProgress by mutableStateOf(false)
        private set

    // Microsoft's and X's sign-in round trips are in the browser too (launchBrowserSignIn)
    var microsoftAuthInProgress by mutableStateOf(false)
        private set

    var xAuthInProgress by mutableStateOf(false)
        private set

    // Continue is enabled: the field holds an email address, a phone number,
    // or a phone number in a format the login does not send. One rule on every
    // app (Sdk.classifyUserAuth).
    var canContinue by mutableStateOf(false)
        private set

    // the field holds a phone number in a format the login does not send:
    // Continue then says how to write it instead of sending it (apple#193,
    // android#298)
    var continueShowsPhoneFormat by mutableStateOf(false)
        private set

    // Continue found such a number: the screen shows it in a snackbar, once
    var phoneFormatNotice by mutableStateOf(false)
        private set

    fun clearPhoneFormatNotice() {
        phoneFormatNotice = false
    }

    var userAuth by mutableStateOf(TextFieldValue(""))

    var loginError by mutableStateOf<String?>(null)
        private set

    var seedphraseAuthInProgress by mutableStateOf(false)
        private set

    val login: (
        ctx: Context,
        api: Api?,
        onLogin: (LoginRequest, AuthLoginResult) -> Unit,
        onNewNetwork: (AuthLoginResult) -> Unit,
    ) -> Unit = login@{ ctx, api, onLogin, onNewNetwork ->

        when {
            userAuthInProgress -> {}
            !canContinue -> {}
            continueShowsPhoneFormat -> {
                phoneFormatNotice = true
            }
            else -> {
                val loginApp = ctx.applicationContext as? MainApplication
                val loginRequest = loginApp?.beginLoginRequest()
                val authApi = loginRequest?.api ?: run {
                    runCatching { android.util.Log.i("AuthDiscovery", "category=api_unavailable") }
                    setLoginError(ctx.getString(R.string.login_error))
                    return@login
                }

                setLoginError(null)
                userAuthInProgress = true

                val args = AuthLoginArgs()
                args.userAuth = userAuth.text.trim()

                authApi.authLogin(args) { result, err ->
                    loginApp.dispatchLoginResult(loginRequest) {
                        viewModelScope.launch {
                            if (!loginApp.isCurrentLoginRequest(loginRequest)) return@launch

                            if (err != null) {
                                CantReachPrompt.shared.report(err)
                                setLoginError(signInFailureMessage(ctx, err, null, null, ctx.getString(R.string.login_error)))
                            } else if (result.error != null) {
                                setLoginError(signInFailureMessage(ctx, null, result.error.code, result.error.message, ctx.getString(R.string.login_error)))
                            } else if (result.authAllowed != null) {

                                if (result.authAllowed.contains("password")) {
                                    // to the login password screen
                                    setLoginError(null)

                                    onLogin(loginRequest, result)
                                } else {
                                    val authAllowed = mutableListOf<String>()
                                    for (i in 0 until result.authAllowed.len()) {
                                        authAllowed.add(result.authAllowed.get(i))
                                    }

                                    setLoginError(ctx.getString(R.string.login_error_auth_allowed, authAllowed.joinToString(",")))
                                }
                            } else {
                                onNewNetwork(result)
                            }

                            // add a delay so when navigating to the next screen,
                            // the "get started" button doesn't flash enabled again
                            delay(200)
                            if (!loginApp.isCurrentLoginRequest(loginRequest)) return@launch
                            userAuthInProgress = false
                        }
                    }
                }
            }
        }
    }

    fun loginWithSeedphrase(
        ctx: Context,
        api: Api?,
        seedphrase: String,
        onSuccess: (LoginRequest, String) -> Unit,
        onError: (String) -> Unit,
    ) {
        if (seedphraseAuthInProgress) return

        val loginApp = ctx.applicationContext as? MainApplication

        val loginRequest = loginApp?.beginLoginRequest()

        val authApi = loginRequest?.api ?: run {
            val msg = ctx.getString(R.string.login_error)
            setLoginError(msg)
            onError(msg)
            return
        }

        setLoginError(null)
        seedphraseAuthInProgress = true

        val normalized = seedphrase.lowercase().trim().replace(Regex("\\s+"), " ")
        val args = AuthLoginArgs()
        args.seedphrase = normalized

        authApi.authLogin(args) { result, err ->
            loginApp.dispatchLoginResult(loginRequest) {
                val networkJwt = if (err == null && result?.error == null) {
                    result?.network?.byJwt?.takeIf(String::isNotEmpty)
                } else {
                    null
                }
                if (networkJwt != null && result != null) {
                    onSuccess(loginRequest, networkJwt)
                    viewModelScope.launch {
                        if (!loginApp.isCurrentLoginRequest(loginRequest)) return@launch
                        seedphraseAuthInProgress = false
                    }
                    return@dispatchLoginResult
                }
                viewModelScope.launch {
                    if (!loginApp.isCurrentLoginRequest(loginRequest)) return@launch
                    if (err != null) {
                        CantReachPrompt.shared.report(err)
                        // never the call's own error (Sdk.signInErrorText)
                        val errorMessage = signInFailureMessage(ctx, err, null, null, ctx.getString(R.string.login_error))
                        setLoginError(errorMessage)
                        onError(errorMessage)
                    } else if (result?.error != null) {
                        // the server's words, else the generic line; the session limit's own
                        val errorMessage = signInFailureMessage(ctx, null, result.error.code, result.error.message, ctx.getString(R.string.login_error))
                        setLoginError(errorMessage)
                        onError(errorMessage)
                    } else {
                        val msg = "Invalid seedphrase"
                        setLoginError(msg)
                        onError(msg)
                    }
                    seedphraseAuthInProgress = false
                }
            }
        }
    }

    val allowGoogleSso = {
        networkSpaceManagerProvider.getNetworkSpace()?.ssoGoogle ?: false
    }

    val googleLogin: (
        context: Context,
        api: Api?,
        token: GoogleIdToken,
        onLogin: (LoginRequest, AuthLoginResult) -> Unit,
        onCreateNetwork: (email: String?, authJwt: String?, userName: String) -> Unit,
    ) -> Unit = googleLogin@{ ctx, api, token, onLogin, onCreateNetwork ->

        if (googleAuthInProgress) {
            return@googleLogin
        }

        val loginApp = ctx.applicationContext as? MainApplication

        val loginRequest = loginApp?.beginLoginRequest()

        val authApi = loginRequest?.api ?: run {
            setLoginError(ctx.getString(R.string.login_error))
            return@googleLogin
        }

        setLoginError(null)
        setGoogleAuthInProgress(true)

        val args = AuthLoginArgs()
        args.authJwt = token.idToken
        args.authJwtType = "google"

        authApi.authLogin(args) { result, err ->
            loginApp.dispatchLoginResult(loginRequest) {
                val networkJwt = if (err == null && result?.error == null) {
                    result?.network?.byJwt?.takeIf(String::isNotEmpty)
                } else {
                    null
                }
                if (networkJwt != null && result != null) {
                    onLogin(loginRequest, result)
                    return@dispatchLoginResult
                }
                viewModelScope.launch {
                    if (!loginApp.isCurrentLoginRequest(loginRequest)) return@launch
                    // googleAuthInProgress = false

                    if (err != null) {
                        CantReachPrompt.shared.report(err)
                        // never the call's own error (Sdk.signInErrorText)
                        setLoginError(signInFailureMessage(ctx, err, null, null, ctx.getString(R.string.error_signing_in_with_google)))
                        setGoogleAuthInProgress(false)
                    } else if (result.error != null) {
                        // the server's words, else Google's generic line; the session limit's own
                        setLoginError(signInRefusalMessage(ctx, result.error.code, result.error.message, ctx.getString(R.string.error_signing_in_with_google)))
                        setGoogleAuthInProgress(false)
                    } else if (result.authAllowed != null) {
                        val authAllowed = mutableListOf<String>()
                        for (i in 0 until result.authAllowed.len()) {
                            authAllowed.add(result.authAllowed.get(i))
                        }

                        setLoginError(ctx.getString(R.string.login_error_auth_allowed, authAllowed.joinToString(",")))
                        setGoogleAuthInProgress(false)
                    } else {
                        setLoginError(null)

                        val authJwt = token.idToken
                        val userName = result.userName

                        onCreateNetwork(
                            token.email,
                            authJwt,
                            userName
                        )
                    }
                }
            }
        }
    }

    fun walletLoginSolana(
        ctx: Context,
        api: Api?,
        publicKey: String,
        signedMessage: String,
        signature: String,
        onLogin: (LoginRequest, AuthLoginResult) -> Unit,
        onCreateNetwork: (blockchain: String, publicKey: String, signedMessage: String, signature: String) -> Unit,
        blockchain: String = "solana",
    ) {

        if (!solanaAuthInProgress) {

            val loginApp = ctx.applicationContext as? MainApplication

            val loginRequest = loginApp?.beginLoginRequest()

            val authApi = loginRequest?.api ?: run {
                setLoginError(ctx.getString(R.string.login_error))
                return
            }

            setLoginError(null)
            setSolanaAuthInProgress(true)

            val args = AuthLoginArgs()
            val walletAuth = WalletAuthArgs()

            walletAuth.publicKey = publicKey
            walletAuth.message = signedMessage
            walletAuth.signature = signature
            walletAuth.blockchain = blockchain

            args.walletAuth = walletAuth

            authApi.authLogin(args) { result, err ->
                loginApp.dispatchLoginResult(loginRequest) {
                    val networkJwt = if (err == null && result?.error == null) {
                        result?.network?.byJwt?.takeIf(String::isNotEmpty)
                    } else {
                        null
                    }
                    if (networkJwt != null && result != null) {
                        onLogin(loginRequest, result)
                        return@dispatchLoginResult
                    }
                    viewModelScope.launch {
                        if (!loginApp.isCurrentLoginRequest(loginRequest)) return@launch
                        // googleAuthInProgress = false

                        if (err != null) {
                            CantReachPrompt.shared.report(err)
                            // a wallet sign-in whose outcome is unknown spent its challenge: sign again (AND-10)
                            setLoginError(signInUnknownOutcomeLine(err, ctx.getString(R.string.wallet_sign_in_outcome_unknown))
                                ?: signInFailureMessage(ctx, err, null, null, ctx.getString(R.string.login_error)))
                            setSolanaAuthInProgress(false)
                        } else if (result.error != null) {
                            setLoginError(signInFailureMessage(ctx, null, result.error.code, result.error.message, ctx.getString(R.string.login_error)))
                            setSolanaAuthInProgress(false)
                        } else {
                            setLoginError(null)

                            onCreateNetwork(
                                blockchain,
                                result.walletAuth.publicKey,
                                result.walletAuth.message,
                                result.walletAuth.signature
                            )
                        }

                        // we can leave the spinner going while we navigate to the next page
                        // it will reset
                        // setSolanaAuthInProgress(false)
                    }
                }
            }
        }
    }

    val walletLoginEthereum: (
        context: Context,
        api: Api?,
        publicKey: String,
        signedMessage: String,
        signature: String,
        onLogin: (LoginRequest, AuthLoginResult) -> Unit,
        onCreateNetwork: (blockchain: String, publicKey: String, signedMessage: String, signature: String) -> Unit
    ) -> Unit = walletLoginEthereum@{ ctx, api, publicKey, signedMessage, signature, onLogin, onCreateNetwork ->

        if (!ethOsAuthInProgress) {

            val loginApp = ctx.applicationContext as? MainApplication

            val loginRequest = loginApp?.beginLoginRequest()

            val authApi = loginRequest?.api ?: run {
                setLoginError(ctx.getString(R.string.login_error))
                return@walletLoginEthereum
            }

            setLoginError(null)
            setEthOsAuthInProgress(true)

            val args = AuthLoginArgs()
            val walletAuth = WalletAuthArgs()

            val blockchain = "ethereum"

            walletAuth.publicKey = publicKey
            walletAuth.message = signedMessage
            walletAuth.signature = signature
            walletAuth.blockchain = blockchain

            args.walletAuth = walletAuth

            authApi.authLogin(args) { result, err ->
                loginApp.dispatchLoginResult(loginRequest) {
                    val networkJwt = if (err == null && result?.error == null) {
                        result?.network?.byJwt?.takeIf(String::isNotEmpty)
                    } else {
                        null
                    }
                    if (networkJwt != null && result != null) {
                        onLogin(loginRequest, result)
                        return@dispatchLoginResult
                    }
                    viewModelScope.launch {
                        if (!loginApp.isCurrentLoginRequest(loginRequest)) return@launch
                        // googleAuthInProgress = false

                        if (err != null) {
                            CantReachPrompt.shared.report(err)
                            // a wallet sign-in whose outcome is unknown spent its challenge: sign again (AND-10)
                            setLoginError(signInUnknownOutcomeLine(err, ctx.getString(R.string.wallet_sign_in_outcome_unknown))
                                ?: signInFailureMessage(ctx, err, null, null, ctx.getString(R.string.login_error)))
                            setEthOsAuthInProgress(false)
                        } else if (result.error != null) {
                            setLoginError(signInFailureMessage(ctx, null, result.error.code, result.error.message, ctx.getString(R.string.login_error)))
                            setEthOsAuthInProgress(false)
                        } else {
                            setLoginError(null)

                            onCreateNetwork(
                                blockchain,
                                result.walletAuth.publicKey,
                                result.walletAuth.message,
                                result.walletAuth.signature
                            )
                        }

                        // we can leave the spinner going while we navigate to the next page
                        // it will reset
                        // setSolanaAuthInProgress(false)
                    }
                }
            }
        }
    }

    val setLoginError: (String?) -> Unit = { msg ->
        loginError = msg
    }

    val setGoogleAuthInProgress: (Boolean) -> Unit = { inProgress ->
        googleAuthInProgress = inProgress
    }

    val setSolanaAuthInProgress: (Boolean) -> Unit = { inProgress ->
        solanaAuthInProgress = inProgress
    }

    val setEthOsAuthInProgress: (Boolean) -> Unit = {
        ethOsAuthInProgress = it
    }

    val setBittensorAuthInProgress: (Boolean) -> Unit = { inProgress ->
        bittensorAuthInProgress = inProgress
    }

    val setAppleAuthInProgress: (Boolean) -> Unit = { inProgress ->
        appleAuthInProgress = inProgress
    }

    val setMicrosoftAuthInProgress: (Boolean) -> Unit = { inProgress ->
        microsoftAuthInProgress = inProgress
    }

    val setXAuthInProgress: (Boolean) -> Unit = { inProgress ->
        xAuthInProgress = inProgress
    }

    val setUserAuth: (TextFieldValue) -> Unit = { newValue ->

        val filteredText = newValue.text.filter { it != ' ' }
        val filteredTextFieldValue = newValue.copy(text = filteredText)

        userAuth = filteredTextFieldValue
        loginError = null

        val classification = Sdk.classifyUserAuth(userAuth.text)
        canContinue = classification.canContinue
        continueShowsPhoneFormat = classification.continueShowsPhoneFormat
    }

    init {
        device = deviceManager.device

        networkSpace = networkSpaceManagerProvider.getNetworkSpace()

    }

}
