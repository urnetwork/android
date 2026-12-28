package com.bringyour.network.ui.login

import com.bringyour.network.ui.connection_region.ConnectionRegionLoginControl
import com.bringyour.network.ui.components.URSnackbarHost
import com.bringyour.network.ui.components.tabletForm
import com.bringyour.network.ui.wallet.BittensorProofFlow
import com.bringyour.network.ui.wallet.BittensorProofSheets
import com.bringyour.network.ui.wallet.bittensorSignatureMismatchText
import android.content.Context
import android.net.Uri
import android.util.Log
import android.widget.Toast
import java.util.Date
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Key
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.login.NetworkServerSelector
import com.bringyour.network.ui.theme.URNetworkTheme
import androidx.compose.ui.res.painterResource
import com.bringyour.network.ui.theme.TextMuted
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import androidx.navigation.compose.rememberNavController
import com.bringyour.network.BuildConfig
import com.bringyour.sdk.AuthLoginResult
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SolanaWalletFailure
import com.bringyour.network.LoginActivity
import com.bringyour.network.LoginRequest
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.TAG
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.components.overlays.WelcomeAnimatedOverlayLogin
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.ethereumphone.walletsdk.WalletSDK

@Composable()
fun LoginInitial(
    navController: NavController,
    loginViewModel: LoginViewModel,
    activityResultSender: ActivityResultSender?,
) {

    val context = LocalContext.current
    val application = context.applicationContext as? MainApplication
    val loginActivity = context as? LoginActivity
    var contentVisible by remember { mutableStateOf(true) }
    var welcomeOverlayVisible by remember { mutableStateOf(false) }
    var noSolanaWalletsFound by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    val hasEthOsWallet = remember {
        hasEthOsWalletService(context)
    }

    LaunchedEffect(Unit) {
        if (loginViewModel.solanaAuthInProgress) {
            loginViewModel.setSolanaAuthInProgress(false)
        }

        if (loginViewModel.ethOsAuthInProgress) {
            loginViewModel.setEthOsAuthInProgress(false)
        }
    }

    // clear the bittensor auth spinner when returning from the sign message browser flow
    LifecycleResumeEffect(Unit) {
        if (loginViewModel.bittensorAuthInProgress) {
            loginViewModel.setBittensorAuthInProgress(false)
        }
        if (loginViewModel.appleAuthInProgress) {
            loginViewModel.setAppleAuthInProgress(false)
        }
        if (loginViewModel.microsoftAuthInProgress) {
            loginViewModel.setMicrosoftAuthInProgress(false)
        }
        if (loginViewModel.xAuthInProgress) {
            loginViewModel.setXAuthInProgress(false)
        }
        onPauseOrDispose {}
    }

    val signIn: (LoginRequest, String, Boolean) -> Unit = { request, networkJwt, ownSignIn ->
        handleLoginFlow(
            request = request,
            networkJwt = networkJwt,
            ownSignIn = ownSignIn,
            scope = scope,
            application = application,
            onContentVisibilityChange = {
                contentVisible = it
            },
            // the session limit says what to do on the error line; any other failure is the toast
            onErr = { message ->
                if (message != null) {
                    loginViewModel.setLoginError(message)
                } else {
                    Toast.makeText(context, context.getString(R.string.error_logging_in_please_try_again), Toast.LENGTH_LONG).show()
                }
            },
            onWelcomeOverlayVisibilityChange = {
                welcomeOverlayVisible = it
            },
            finishAuthenticatedLoginAfterWelcome = {
                loginActivity?.finishAuthenticatedLoginAfterWelcome(request)
            }
        )
    }
    val onLogin: (LoginRequest, String) -> Unit = { request, networkJwt -> signIn(request, networkJwt, true) }
    // an auth code was made elsewhere, by whoever is signed in there
    val onAuthCodeLogin: (LoginRequest, String) -> Unit = { request, networkJwt -> signIn(request, networkJwt, false) }

    // a wallet that did not sign: the sdk's message for why, every app's; no
    // wallet app is the no-wallets alert, whose text is that message
    val showSolanaWalletFailed: (SolanaWalletFailure) -> Unit = { failure ->
        if (failure.failure == Sdk.SolanaWalletFailureNoWallet) {
            noSolanaWalletsFound = true
        } else {
            loginViewModel.setLoginError(solanaWalletFailureText(context, failure))
        }
    }

    val onCreateNetworkWallet: (
        blockchain: String,
        publicKey: String,
        signedMessage: String,
        signature: String
            ) -> Unit = { blockchain, pk, signedMessage, signature ->

        if (blockchain == "solana") {
            scope.launch {
                activityResultSender?.let { sender ->
                    // the sign-in's spinner can still run here, and with it every
                    // sign-in button is off: each failure ends it, so the user can
                    // start again
                    val api = application?.api
                    if (api == null) {
                        loginViewModel.setSolanaAuthInProgress(false)
                        loginViewModel.setLoginError(context.getString(R.string.login_error))
                        return@launch
                    }

                    // the message/signature this callback was invoked with were
                    // already consumed by the just-completed /auth/login call —
                    // fetch and sign a brand-new challenge before creating the network
                    when (val result = requestAndSignSolanaChallenge(sender, api)) {
                        is SolanaChallengeSignResult.Success -> {
                            Log.d("LoginInitial", "onCreateNetworkWallet (solana) signed pk=${result.signed.publicKey.isNotEmpty()}, message=${result.signed.message.isNotEmpty()}, signature=${result.signed.signature.isNotEmpty()}")

                            if (result.signed.publicKey != pk) {
                                loginViewModel.setSolanaAuthInProgress(false)
                                loginViewModel.setLoginError("Wallet account changed. Please use the same account for create network.")
                                return@launch
                            }

                            val bundle = WalletCreateBundle(
                                blockchain = "solana",
                                publicKey = result.signed.publicKey,
                                signedMessage = result.signed.message,
                                signature = result.signed.signature
                            )

                            navController.navigate("create-network-wallet/${bundle.toBase64Json()}")
                        }
                        is SolanaChallengeSignResult.WalletFailed -> {
                            loginViewModel.setSolanaAuthInProgress(false)
                            showSolanaWalletFailed(result.failure)
                        }
                        // the server's challenge failed, not the wallet
                        is SolanaChallengeSignResult.ChallengeUnavailable -> {
                            loginViewModel.setSolanaAuthInProgress(false)
                            loginViewModel.setLoginError(context.getString(R.string.login_error))
                        }
                    }
                }
            }
        } else {
            // Ethereum path (out of scope): server does not require a wallet
            // challenge for this blockchain today — keep prior behavior as-is.
            val encodedPublicKey = Uri.encode(pk)
            val encodedSignedMessage = Uri.encode(signedMessage)
            val encodedSignature = Uri.encode(signature)
            val encodedBlockchain = Uri.encode(blockchain)

            navController.navigate("create-network/${encodedBlockchain}/${encodedPublicKey}/${encodedSignedMessage}/${encodedSignature}")
        }
    }

    val connectSolanaWallet = {
        scope.launch {
            activityResultSender?.let { sender ->
                val api = application?.api
                if (api == null) {
                    loginViewModel.setLoginError(context.getString(R.string.login_error))
                    return@launch
                }

                when (val result = requestAndSignSolanaChallenge(sender, api)) {
                    is SolanaChallengeSignResult.Success -> {
                        loginViewModel.walletLoginSolana(
                            context,
                            api,
                            result.signed.publicKey,
                            result.signed.message,
                            result.signed.signature,
                            { request, loginResult -> onLogin(request, loginResult.network.byJwt) },
                            onCreateNetworkWallet
                        )
                    }
                    is SolanaChallengeSignResult.WalletFailed -> {
                        showSolanaWalletFailed(result.failure)
                    }
                    // the server's challenge failed, not the wallet
                    is SolanaChallengeSignResult.ChallengeUnavailable -> {
                        loginViewModel.setLoginError(context.getString(R.string.login_error))
                    }
                }
            }
        }
    }

    val connectEthOSWallet: () -> Unit = {

        if (hasEthOsWallet) {

            scope.launch(Dispatchers.IO) {
                try {
                    val wallet = WalletSDK(
                        context = context,
                        bundlerRPCUrl = BuildConfig.BUNDLER_RPC_URL,
                        // optional: override default web3 provider used for reads (eth_call, code, etc.)
//                web3jInstance = Web3j.build(HttpService("https://base.llamarpc.com")/)
                    )

                    val timestamp = Date().time.toString()
                    val message = "Welcome to URnetwork - $timestamp"

                    val address = wallet.getAddress()

                    val signature = wallet.signMessage(
                        message = message,
                        chainId = 1,
                        // type = "personal_sign" // optional (default)
                    )

                    loginViewModel.walletLoginEthereum(
                        context,
                        application?.api,
                        address,
                        message,
                        signature,
                        { request, result ->
                            onLogin(request, result.network.byJwt)
                        },
                        onCreateNetworkWallet
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "EthOS wallet error", e)
                    loginViewModel.setLoginError("EthOS wallet error: ${e.message}")
                }
            }

        } else {
            Toast.makeText(context, context.getString(R.string.no_ethos_wallet_found), Toast.LENGTH_SHORT).show()
        }

    }

    // Talisman or TAO.com: neither documents a mobile connect interface, so
    // the user signs the shown challenge in the wallet and pastes the proof
    val bittensorLogin = remember {
        BittensorLoginController(
            flow = BittensorProofFlow(nowMillis = System::currentTimeMillis),
            scope = scope,
            api = { application?.api },
            application = application,
            setLoginError = loginViewModel.setLoginError,
            setInProgress = loginViewModel.setBittensorAuthInProgress,
            defaultError = { context.getString(R.string.login_error) },
            onNetworkJwt = onLogin,
            onCreateNetwork = { bundle ->
                navController.navigate("create-network-wallet/${bundle.toBase64Json()}")
            },
            openUrl = { url -> launchBittensorBridge(context, url) },
            signatureMismatchText = { walletId -> bittensorSignatureMismatchText(context, walletId) },
        )
    }

    // back from the WalletConnect page: a bridge that already returned is done
    LifecycleResumeEffect(bittensorLogin) {
        bittensorLogin.onResumed()
        onPauseOrDispose {}
    }

    val connectBittensorWallet = {
        bittensorLogin.start()
    }

    // Apple has no Android SDK: Apple's own web flow runs in a Custom Tab and
    // the api's callback returns through ur://oauth/apple (handled by the LoginActivity)
    val connectApple = {
        loginViewModel.setLoginError(null)
        val apiUrl = application?.networkSpaceManagerProvider?.getNetworkSpace()?.apiUrl
        if (launchAppleOAuth(context, apiUrl)) {
            loginViewModel.setAppleAuthInProgress(true)
        } else {
            loginViewModel.setLoginError(context.getString(R.string.login_error))
        }
    }

    // Microsoft and X: the sdk's browser flow in a Custom Tab, returned by the
    // api through ur://oauth/microsoft and ur://oauth/x (handled by the LoginActivity)
    val connectBrowserSignIn: (BrowserSignInProvider) -> Unit = { provider ->
        loginViewModel.setLoginError(null)
        val apiUrl = application?.networkSpaceManagerProvider?.getNetworkSpace()?.apiUrl
        if (launchBrowserSignIn(context, provider, apiUrl)) {
            when (provider) {
                BrowserSignInProvider.MICROSOFT -> loginViewModel.setMicrosoftAuthInProgress(true)
                BrowserSignInProvider.X -> loginViewModel.setXAuthInProgress(true)
            }
        } else {
            loginViewModel.setLoginError(context.getString(provider.errorRes))
        }
    }

    // the seed sign-in is a slide-up sheet, like the auth code sign-in
    var seedphraseLoginSheetVisible by rememberSaveable { mutableStateOf(false) }
    val onSeedphraseLogin: () -> Unit = {
        seedphraseLoginSheetVisible = true
    }

    val onInstantAccountCreate: () -> Unit = {
        navController.navigate("create-network-instant")
    }

    // Continue with a phone number the login does not send says how to write it
    // (LoginViewModel.continueShowsPhoneFormat, apple#193, android#298)
    val phoneFormatSnackbar = remember { SnackbarHostState() }
    val phoneFormatMessage = stringResource(id = R.string.user_auth_phone_format)
    // its own scope: clearing the notice restarts this effect, which would end
    // a snackbar shown from inside it
    val phoneFormatScope = rememberCoroutineScope()
    LaunchedEffect(loginViewModel.phoneFormatNotice) {
        if (loginViewModel.phoneFormatNotice) {
            loginViewModel.clearPhoneFormatNotice()
            phoneFormatScope.launch {
                phoneFormatSnackbar.showSnackbar(message = phoneFormatMessage, withDismissAction = true)
            }
        }
    }

    LoginInitial(
        navController,
        userAuth = loginViewModel.userAuth,
        setUserAuth = loginViewModel.setUserAuth,
        userAuthInProgress = loginViewModel.userAuthInProgress,
        canContinue = loginViewModel.canContinue,
        snackbarHostState = phoneFormatSnackbar,
        login = loginViewModel.login,
        googleLogin = loginViewModel.googleLogin,
        loginError = loginViewModel.loginError,
        setGoogleAuthInProgress = loginViewModel.setGoogleAuthInProgress,
        setLoginError = loginViewModel.setLoginError,
        googleAuthInProgress = loginViewModel.googleAuthInProgress,
        allowGoogleSso = loginViewModel.allowGoogleSso,
        solanaLogin = {
            connectSolanaWallet()
                      },
        ethOsLogin = connectEthOSWallet,
        hasEthOsWallet = hasEthOsWallet,
        solanaAuthInProgress = loginViewModel.solanaAuthInProgress,
        ethOsAuthInProgress = loginViewModel.ethOsAuthInProgress,
        bittensorLogin = {
            connectBittensorWallet()
        },
        bittensorAuthInProgress = loginViewModel.bittensorAuthInProgress,
        appleLogin = {
            connectApple()
        },
        appleAuthInProgress = loginViewModel.appleAuthInProgress,
        microsoftLogin = {
            connectBrowserSignIn(BrowserSignInProvider.MICROSOFT)
        },
        microsoftAuthInProgress = loginViewModel.microsoftAuthInProgress,
        xLogin = {
            connectBrowserSignIn(BrowserSignInProvider.X)
        },
        xAuthInProgress = loginViewModel.xAuthInProgress,
        onLogin = onLogin,
        onAuthCodeLogin = onAuthCodeLogin,
        contentVisible = contentVisible,
        setContentVisible = {
            contentVisible = it
        },
        welcomeOverlayVisible = welcomeOverlayVisible,
        setWelcomeOverlayVisible = {
            welcomeOverlayVisible = it
        },
        onSeedphraseLogin = onSeedphraseLogin,
        onInstantAccountCreate = onInstantAccountCreate
    )

    BittensorProofSheets(
        flow = bittensorLogin.flow,
        onChoose = bittensorLogin::choose,
        onSubmit = bittensorLogin::submit,
    )

    SeedphraseLoginSheet(
        isPresenting = seedphraseLoginSheetVisible,
        setIsPresenting = { seedphraseLoginSheetVisible = it },
        // deliberately not the welcome-overlay login flow: its delays only exist
        // to time the overlay, which this sheet doesn't show, and they leave a
        // window where the session is already persisted but the login hasn't
        // finished
        onLogin = { request, jwt ->
            val application = context.applicationContext as? com.bringyour.network.MainApplication
            val loginActivity = context as? com.bringyour.network.LoginActivity
            application?.authenticateOwnSignIn(request, jwt, newNetwork = false) { completion ->
                when (completion) {
                    is com.bringyour.network.LoginClientCompletion.Ready ->
                        loginActivity?.finishAuthenticatedLoginNow(request)
                    is com.bringyour.network.LoginClientCompletion.Failed -> {
                        android.util.Log.e("LoginInitial", "auth client finish err: ${completion.message}")
                        // the session limit says what to do on the error line; any other failure is the toast
                        val sessionLimitMessage = signInClientFailureMessage(context, completion)
                        if (sessionLimitMessage != null) {
                            loginViewModel.setLoginError(sessionLimitMessage)
                        } else {
                            android.widget.Toast.makeText(context, context.getString(R.string.error_logging_in_please_try_again), android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    )

    if (noSolanaWalletsFound) {

        NoSolanaWalletsAlert(
            onDismiss = {
                noSolanaWalletsFound = false
            }
        )

    }

}

@Composable()
fun LoginInitial(
    navController: NavController,
    userAuth: TextFieldValue,
    setUserAuth: (TextFieldValue) -> Unit,
    userAuthInProgress: Boolean,
    // Continue is enabled (Sdk.classifyUserAuth). A phone number in a format
    // the login does not send keeps it enabled, and it says how to write it.
    canContinue: Boolean,
    snackbarHostState: SnackbarHostState? = null,
    login: (
        ctx: Context,
        api: Api?,
        onLogin: (LoginRequest, AuthLoginResult) -> Unit,
        onNewNetwork: (AuthLoginResult) -> Unit,
    ) -> Unit,
    googleLogin: (
        context: Context,
        api: Api?,
        token: GoogleIdToken,
        onLogin: (LoginRequest, AuthLoginResult) -> Unit,
        onCreateNetwork: (email: String?, authJwt: String?, userName: String) -> Unit,
    ) -> Unit,
    loginError: String?,
    setLoginError: (String?) -> Unit,
    googleAuthInProgress: Boolean,
    setGoogleAuthInProgress: (Boolean) -> Unit,
    allowGoogleSso: () -> Boolean,
    solanaLogin: () -> Unit,
    ethOsLogin: () -> Unit,
    hasEthOsWallet: Boolean,
    solanaAuthInProgress: Boolean,
    ethOsAuthInProgress: Boolean,
    bittensorLogin: () -> Unit,
    bittensorAuthInProgress: Boolean,
    appleLogin: () -> Unit = {},
    appleAuthInProgress: Boolean = false,
    microsoftLogin: () -> Unit = {},
    microsoftAuthInProgress: Boolean = false,
    xLogin: () -> Unit = {},
    xAuthInProgress: Boolean = false,
    onLogin: (LoginRequest, String) -> Unit,
    onAuthCodeLogin: (LoginRequest, String) -> Unit,
    contentVisible: Boolean,
    setContentVisible: (Boolean) -> Unit,
    welcomeOverlayVisible: Boolean,
    setWelcomeOverlayVisible: (Boolean) -> Unit,
    onSeedphraseLogin: () -> Unit,
    onInstantAccountCreate: () -> Unit,
) {

    val context = LocalContext.current
    val application = context.applicationContext as? MainApplication

    val scope = rememberCoroutineScope()

    var authCodeLoginSheetVisible by rememberSaveable { mutableStateOf(false) }

    val setAuthCodeLoginSheetVisible: (Boolean) -> Unit = { isVisible ->
        authCodeLoginSheetVisible = isVisible
    }

    val loginActivity = context as? LoginActivity

    val navigateToLoginPassword: (LoginRequest, AuthLoginResult) -> Unit = { _, result ->
        navController.navigateAfterSignIn("login-password/${Uri.encode(result.userAuth)}", loginActivity)
    }

    val onNewNetwork: (AuthLoginResult) -> Unit = { result ->
        navController.navigateAfterSignIn("create-network/${Uri.encode(result.userAuth)}", loginActivity)
    }

    val googleClientId = stringResource(id = R.string.google_client_id)
    val createNetworkLoginError = stringResource(id = R.string.create_network_error)


    LaunchedEffect(Unit) {
        setGoogleAuthInProgress(false)
        // the picker asks again on every sign-in
        forgetGoogleSignIn(context)
    }

    val onNetworkCreateGoogle: (
        email: String?,
        authJwt: String?,
        userName: String
            ) -> Unit = { email, authJwt, userName ->
        navController.navigateAfterSignIn("create-network-jwt/google/${Uri.encode(email)}/${Uri.encode(authJwt)}/${Uri.encode(userName)}", loginActivity)
    }

    // Google's account picker through Credential Manager (GoogleIdSignIn.kt),
    // then the sign-in with the account's ID token
    val googleSignIn: () -> Unit = {
        scope.launch {
            when (val signIn = signInWithGoogle(context, googleClientId)) {
                is GoogleIdSignIn.Signed -> googleLogin(
                    context,
                    application?.api,
                    signIn.token,
                    { request, result ->
                        onLogin(request, result.network.byJwt)
                    },
                    onNetworkCreateGoogle
                )
                is GoogleIdSignIn.Failed -> signIn.message?.let { setLoginError(it) }
            }
        }
    }

    val loginTitleSize: TextUnit = dimensionResource(id = R.dimen.login_title_size).value.sp

    AnimatedVisibility(
        visible = contentVisible,
        enter = EnterTransition.None,
        exit = fadeOut()
    ) {

        Scaffold(
            snackbarHost = {
                snackbarHostState?.let { URSnackbarHost(hostState = it) }
            }
        ) { innerPadding ->

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

                Column(
                    modifier = Modifier.imePadding()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            stringResource(id = R.string.welcome_to_urnetwork),
                            style = MaterialTheme.typography.headlineLarge,
                            fontSize = loginTitleSize,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(modifier = Modifier.height(dimensionResource(id = R.dimen.login_margin_lg)))

                    LoginInitialActions(
                        userAuth = userAuth,
                        setUserAuth = setUserAuth,
                        userAuthInProgress = userAuthInProgress,
                        canContinue = canContinue,
                        googleAuthInProgress = googleAuthInProgress,
                        loginError = loginError,
                        onLogin = {
                            (context.applicationContext as? MainApplication)?.teamSignIn?.look(userAuth.text)
                            login(
                                context,
                                application?.api,
                                navigateToLoginPassword,
                                onNewNetwork,
                            )
                        },
                        onGoogleLogin = {
                            googleSignIn()
                        },
                        allowGoogleSso = allowGoogleSso,
                        onSolanaLogin = solanaLogin,
                        solanaAuthInProgress = solanaAuthInProgress,
                        onEthOsLogin = ethOsLogin,
                        hasEthOsWallet = hasEthOsWallet,
                        ethOsAuthInProgress = ethOsAuthInProgress,
                        onBittensorLogin = bittensorLogin,
                        bittensorAuthInProgress = bittensorAuthInProgress,
                        onAppleLogin = appleLogin,
                        appleAuthInProgress = appleAuthInProgress,
                        onMicrosoftLogin = microsoftLogin,
                        microsoftAuthInProgress = microsoftAuthInProgress,
                        onXLogin = xLogin,
                        xAuthInProgress = xAuthInProgress,
                        launchAuthCodeLoginSheet = {
                            setAuthCodeLoginSheetVisible(true)
                        },
                        onSeedphraseLogin = onSeedphraseLogin,
                        onInstantAccountCreate = onInstantAccountCreate
                    )

                    // optional: how the app reaches URnetwork (ingress dns)
                    ConnectionRegionLoginControl(
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )

                    // what earlier sign-ins left on this phone, for whoever can't sign in any more
                    LeftDataControl(Modifier.align(Alignment.CenterHorizontally))
                }

            }
        }
    }

    AuthCodeLoginSheet(
        isPresenting = authCodeLoginSheetVisible,
        setIsPresenting = {
            setAuthCodeLoginSheetVisible(it)
        },
        onLogin = onAuthCodeLogin
    )

    if (welcomeOverlayVisible) {

        WelcomeAnimatedOverlayLogin()

    }
}

@Composable
fun LoginInitialActions(
    userAuth: TextFieldValue,
    setUserAuth: (TextFieldValue) -> Unit,
    userAuthInProgress: Boolean,
    canContinue: Boolean,
    googleAuthInProgress: Boolean,
    loginError: String?,
    onLogin: () -> Unit,
    onGoogleLogin: () -> Unit,
    allowGoogleSso: () -> Boolean,
    onSolanaLogin: () -> Unit,
    onEthOsLogin: () -> Unit,
    hasEthOsWallet: Boolean,
    ethOsAuthInProgress: Boolean,
    solanaAuthInProgress: Boolean,
    onBittensorLogin: () -> Unit,
    bittensorAuthInProgress: Boolean,
    onAppleLogin: () -> Unit = {},
    appleAuthInProgress: Boolean = false,
    onMicrosoftLogin: () -> Unit = {},
    microsoftAuthInProgress: Boolean = false,
    onXLogin: () -> Unit = {},
    xAuthInProgress: Boolean = false,
    launchAuthCodeLoginSheet: () -> Unit,
    onSeedphraseLogin: () -> Unit,
    onInstantAccountCreate: () -> Unit,
) {
    val isLoginInProgress = userAuthInProgress || googleAuthInProgress || appleAuthInProgress || microsoftAuthInProgress || xAuthInProgress || solanaAuthInProgress || bittensorAuthInProgress || ethOsAuthInProgress

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        Column(
            modifier = Modifier
                .tabletForm(),
            horizontalAlignment = Alignment.Start
        ) {

            TeamLinkNotice()

            // the login stack rule (LoginStack.kt): this flavor's wallet leads,
            // then the single sign-on stack (the sdk's providers, in its
            // order), then up to three full-width buttons, then icon tiles
            // four per row with each row filled; this flavor's lists
            val ssoStack = rememberSsoSignInStack()
            LoginStack(
                leading = listOf(
                    bittensorLoginMethod(onClick = onBittensorLogin, processing = bittensorAuthInProgress)
                ),
                sso = ssoStack.map { provider ->
                    when (provider) {
                        SsoSignInMethod.GOOGLE -> SsoLoginMethod(provider = provider, onClick = onGoogleLogin, processing = googleAuthInProgress)
                        SsoSignInMethod.APPLE -> SsoLoginMethod(provider = provider, onClick = onAppleLogin, processing = appleAuthInProgress)
                        SsoSignInMethod.MICROSOFT -> SsoLoginMethod(provider = provider, onClick = onMicrosoftLogin, processing = microsoftAuthInProgress)
                        SsoSignInMethod.X -> SsoLoginMethod(provider = provider, onClick = onXLogin, processing = xAuthInProgress)
                    }
                },
                full = listOf(
                    instantAccountLoginMethod(onClick = onInstantAccountCreate)
                ),
                tiles = listOf(
                    secretKeyLoginMethod(onClick = onSeedphraseLogin),
                    authCodeLoginMethod(onClick = launchAuthCodeLoginSheet, tile = true),
                    solanaLoginMethod(onClick = onSolanaLogin, processing = solanaAuthInProgress, tile = true)
                ),
                enabled = !isLoginInProgress
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    stringResource(id = R.string.or),
                    color = TextMuted
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            /**
             * Email / phone
             */
            URTextInput(
                value = userAuth,
                onValueChange = {
                    setUserAuth(it)
                },
                placeholder = stringResource(id = R.string.user_auth_placeholder),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Go
                ),
                onGo = {
                    if (!isLoginInProgress && canContinue) {
                        onLogin()
                    }
                },
                label = stringResource(id = R.string.user_auth_label),
                enabled = !isLoginInProgress,
                modifier = Modifier.testTag("acceptance.password.user")
            )

            Spacer(modifier = Modifier.height(16.dp))

            URButton(
                onClick = {
                    onLogin()
                },
                enabled = !isLoginInProgress && canContinue,
                isProcessing = userAuthInProgress,
                modifier = Modifier.testTag("acceptance.password.next")
            ) { buttonTextStyle ->
                Text(stringResource(id = R.string.get_started), style = buttonTextStyle)
            }

            if (!loginError.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                URInlineErrorText(loginError, Modifier.testTag("acceptance.password.discovery-error"))
            }

            TeamSignInSection()

            Spacer(modifier = Modifier.height(16.dp))

            NetworkServerSelector(enabled = !isLoginInProgress)
        }
    }

}

fun hasEthOsWalletService(context: Context): Boolean {
    // from the docs https://docs.freedomfactory.io/build/jvm-sdk#groovy
    return context.getSystemService("wallet") != null
}

@Preview()
@Composable
private fun LoginInitialPreview() {

    val navController = rememberNavController()

    val login: (
        Context,
        Api?,
        (LoginRequest, AuthLoginResult) -> Unit,
        (AuthLoginResult) -> Unit,
    ) -> Unit = { context, api, onLogin, onNewNetwork ->

    }

    val googleLogin : (
        Context,
        Api?,
        GoogleIdToken,
        (LoginRequest, AuthLoginResult) -> Unit,
        (email: String?, authJwt: String?, userName: String) -> Unit,
    ) -> Unit = { context, api, account, onLogin, onNewNetwork ->

    }

    URNetworkTheme {
        Scaffold(
            modifier = Modifier.fillMaxSize()
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                LoginInitial(
                    navController = navController,
                    userAuth = TextFieldValue("hello@ur.io"),
                    setUserAuth = {},
                    userAuthInProgress = false,
                    canContinue = true,
                    login = login,
                    googleLogin = googleLogin,
                    loginError = null,
                    setLoginError = {},
                    googleAuthInProgress = false,
                    setGoogleAuthInProgress = {},
                    allowGoogleSso = { true },
                    solanaAuthInProgress = false,
                    ethOsAuthInProgress = false,
                    solanaLogin = {},
                    ethOsLogin = {},
                    hasEthOsWallet = true,
                    bittensorAuthInProgress = false,
                    bittensorLogin = {},
                    onLogin = { _, _ -> },
                    onAuthCodeLogin = { _, _ -> },
                    contentVisible = true,
                    setContentVisible = {},
                    welcomeOverlayVisible = false,
                    setWelcomeOverlayVisible = {},
                    onSeedphraseLogin = {},
                    onInstantAccountCreate = {},
                )
            }
        }
    }
}

@Preview(
    name = "Landscape Preview",
    device = "spec:width=1920dp,height=1080dp,dpi=480"
)
@Composable
private fun LoginInitialLandscapePreview() {
    val navController = rememberNavController()

    val login: (
        Context,
        Api?,
        (LoginRequest, AuthLoginResult) -> Unit,
        (AuthLoginResult) -> Unit,
    ) -> Unit = { context, api, onLogin, onNewNetwork ->

    }

    val googleLogin : (
        Context,
        Api?,
        GoogleIdToken,
        (LoginRequest, AuthLoginResult) -> Unit,
        (email: String?, authJwt: String?, userName: String) -> Unit,
    ) -> Unit = { context, api, account, onLogin, onNewNetwork ->

    }

    URNetworkTheme {
        Scaffold(
            modifier = Modifier.fillMaxSize()
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                LoginInitial(
                    navController = navController,
                    userAuth = TextFieldValue("hello@ur.io"),
                    setUserAuth = {},
                    userAuthInProgress = false,
                    canContinue = true,
                    login = login,
                    googleLogin = googleLogin,
                    loginError = null,
                    setLoginError = {},
                    googleAuthInProgress = false,
                    setGoogleAuthInProgress = {},
                    allowGoogleSso = { true },
                    solanaAuthInProgress = false,
                    ethOsAuthInProgress = false,
                    solanaLogin = {},
                    ethOsLogin = {},
                    hasEthOsWallet = true,
                    bittensorAuthInProgress = false,
                    bittensorLogin = {},
                    onLogin = { _, _ -> },
                    onAuthCodeLogin = { _, _ -> },
                    contentVisible = true,
                    setContentVisible = {},
                    welcomeOverlayVisible = false,
                    setWelcomeOverlayVisible = {},
                    onSeedphraseLogin = {},
                    onInstantAccountCreate = {},
                )
            }
        }
    }
}
