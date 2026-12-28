package com.bringyour.network

import android.content.Intent
import android.graphics.Color.TRANSPARENT
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import android.util.Log
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.bringyour.sdk.WalletAuthArgs
import com.bringyour.network.sidecar.SidecarConnectPages
import com.bringyour.network.ui.LoginNavHost
import com.bringyour.network.ui.login.BITTENSOR_SIGN_PURPOSE_CONNECT
import com.bringyour.network.ui.login.BITTENSOR_SIGN_PURPOSE_CREATE
import com.bringyour.network.ui.login.bittensorFailureUri
import com.bringyour.network.ui.login.bittensorRefusalMessage
import com.bringyour.network.ui.login.bittensorProofUri
import com.bringyour.network.ui.wallet.BittensorProofRequest
import com.bringyour.network.ui.wallet.BittensorReturnAction
import com.bringyour.network.ui.wallet.BittensorWallets
import com.bringyour.network.ui.wallet.bittensorReturnAction
import com.bringyour.network.ui.wallet.startBittensorBridgeProof
import com.bringyour.network.ui.wallet.forwardSnConsentReturn
import com.bringyour.network.ui.wallet.forwardTop200WalletReturn
import com.bringyour.network.ui.wallet.snConsentReturn
import com.bringyour.network.ui.wallet.top200WalletReturn
import com.bringyour.network.ui.login.BITTENSOR_SIGN_PURPOSE_LOGIN
import com.bringyour.network.ui.login.LoginCreateNetworkParams
import com.bringyour.network.ui.login.LoginViewModel
import com.bringyour.network.ui.login.launchBittensorSignMessage
import com.bringyour.network.ui.login.AUTH_JWT_TYPE_APPLE
import com.bringyour.network.ui.login.AppleOAuthSession
import com.bringyour.network.ui.login.SsoOAuthTake
import com.bringyour.network.ui.login.SsoOAuthReturnRoute
import com.bringyour.network.ui.login.ssoOAuthReturnRoute
import com.bringyour.network.ui.login.BrowserSignInOutcome
import com.bringyour.network.ui.login.BrowserSignInProvider
import com.bringyour.network.ui.login.SSO_OAUTH_PURPOSE_LOGIN
import com.bringyour.network.ui.login.finishBrowserSignIn
import com.bringyour.network.ui.login.browserSignInReturnProvider
import com.bringyour.network.ui.login.browserSignInEmail
import com.bringyour.network.ui.login.browserSignInNetworkName
import com.bringyour.network.ui.login.browserSignInReturnRoute
import com.bringyour.network.ui.login.browserSignInStore
import com.bringyour.network.ui.settings.bittensorAddReturn
import com.bringyour.network.ui.settings.forwardBrowserAddSignInReturn
import com.bringyour.network.ui.settings.forwardNameReturn
import com.bringyour.network.ui.settings.forwardSsoAddSignInReturn
import com.bringyour.network.ui.login.SsoProvider
import com.bringyour.network.ui.login.SsoLoginOutcome
import com.bringyour.network.ui.login.GoogleOAuthSession
import com.bringyour.network.ui.login.isGoogleOAuthReturn
import com.bringyour.network.ui.login.ssoLoginOutcome
import com.bringyour.network.ui.login.ssoOAuthReturn
import com.bringyour.network.ui.settings.forwardBittensorAddSignInReturn
import com.bringyour.network.ui.login.appleOAuthUserName
import com.bringyour.network.ui.login.isAppleOAuthReturn
import com.bringyour.network.ui.login.ssoJwtPayload
import com.bringyour.network.ui.login.requestBittensorChallenge
import com.bringyour.network.ui.login.signInClientFailureMessage
import com.bringyour.network.ui.login.signInErrorMessage
import com.bringyour.network.ui.login.signInFailureMessage
import com.bringyour.network.ui.login.signInUnknownOutcomeLine
import com.bringyour.network.ui.login.signInRefusalLine
import com.bringyour.network.ui.login.signInRefusalMessage
import com.bringyour.network.ui.wallet.SnWalletConnectExtras
import com.bringyour.network.ui.shell.SectionLinks
import com.bringyour.network.ui.wallet.Top200Bindings
import com.bringyour.network.ui.wallet.forwardTop200SignLink
import com.bringyour.network.ui.theme.AppAppearance
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.AuthCodeLoginArgs
import com.bringyour.sdk.AuthLoginArgs
import com.bringyour.sdk.Sdk
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender

@AndroidEntryPoint
class LoginActivity : AppCompatActivity() {

    private var app : MainApplication? = null
    // whether onCreate's work past the application state has run (createWithApplicationState)
    private var createdWithApplicationState = false


    private var referralCode by mutableStateOf<String?>(null)

    private val loginViewModel: LoginViewModel by viewModels()

    val activityResultSender = ActivityResultSender(this)

    private var promptAccountSwitch by mutableStateOf(false)
    private var currentNetworkName by mutableStateOf<String?>(null)
    private var targetJwt by mutableStateOf<String?>(null)
    private var targetLoginRequest by mutableStateOf<LoginRequest?>(null)
    private var targetUrl: String? = null
    private var defaultLocation: String? = null
    private var startInstantCreate by mutableStateOf(false)
    private var isLoadingAuthCode by mutableStateOf(false)
    // "Sign in to <network>?": a sign-in a link brought from outside the app
    // while signed out waits for the user (SignInLinkScreen); its sign-in is
    // targetJwt and targetLoginRequest
    private var promptLinkSignIn by mutableStateOf(false)
    private var linkNetworkName by mutableStateOf<String?>(null)

    // the entrance animation before the main activity opens, for the sign-ins
    // that complete in this activity rather than on a login screen
    private var welcomeOverlayVisible by mutableStateOf(false)
    private var walletCreateNetworkParams by mutableStateOf<LoginCreateNetworkParams.LoginCreateWalletParams?>(null)
    private var jwtCreateNetworkParams by mutableStateOf<LoginCreateNetworkParams.LoginCreateAuthJwtParams?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {

        val lightTransparentStyle = SystemBarStyle.dark(
            scrim = TRANSPARENT
        )
        enableEdgeToEdge(
            statusBarStyle = lightTransparentStyle,
            navigationBarStyle = lightTransparentStyle
        )

        super.onCreate(savedInstanceState)

        // the appearance setting's theme for the window, from the start
        AppAppearance.apply(this)

        app = application as MainApplication

        // immutable shadow
        val app = app ?: return

        // A process started here restores the saved session after the sdk's
        // startup (MainApplication's applicationStartup). The window draws its
        // first frame without waiting for it, and the creation continues once
        // the state is ready: at once when it already is, as on every start
        // but a cold one. An instance saved before it continued never handled
        // its link, so the next one does.
        val firstCreation = savedInstanceState == null ||
            savedInstanceState.getBoolean(STATE_CREATION_PENDING, false)
        app.whenApplicationStateReady(this) {
            createWithApplicationState(firstCreation)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_CREATION_PENDING, !createdWithApplicationState)
    }

    /**
     * The rest of the creation, once the application state is ready (onCreate).
     * [firstCreation]: no earlier instance of this activity handled its link.
     */
    private fun createWithApplicationState(firstCreation: Boolean) {
        createdWithApplicationState = true

        // immutable shadow
        val app = app ?: return

        val action: String? = intent?.action

        if (Intent.ACTION_VIEW == action) {
            // the log names a link's kind, never its text: a link carries sign-ins,
            // addresses and signatures
            Log.i(TAG, "Login Activity hitting Intent.ACTION_VIEW == action")
            // a recreated activity already handled its link: running it again
            // would repeat the sign-in (an ur://…?auth_code= hand-off twice)
            intent?.data?.takeIf { firstCreation }?.let { u ->
                // the end of a sign-in to a cloud, which a page of the sidecar's waits for
                if (SidecarConnectPages.cameBack(this, u)) {
                    finish()
                    return
                }
                // a Microsoft or X sign-in return, else null
                val browserSignIn = browserSignInReturnProvider(u)
                if (Sdk.isSidecarNameReturnUrl(u.toString())) {
                    // X's answer to a claim of the network's name (ur://oauth/x-name): the
                    // page Name takes it. It signs nobody in, and signed out it does nothing
                    if (app.device != null) {
                        forwardNameReturn(this, u, MainActivity::class.java)
                        return
                    }
                } else if (Sdk.isTeamSignInReturnUrl(u.toString())) {
                    // a Team's own provider (ur://oauth/sso, TeamSignIn.kt): the attempt that
                    // waits for it signs in on the sign-in screen; never over an account
                    if (app.device != null) {
                        navigateToMain()
                        return
                    }
                    app.teamSignIn.returned(u.toString())
                } else if (isAppleOAuthReturn(u)) {
                    if (app.device != null && ssoOAuthReturnRoute(
                            AppleOAuthSession.attempts(this),
                            u.getQueryParameter("state"),
                        ) == SsoOAuthReturnRoute.ADD_SIGN_IN
                    ) {
                        // Settings' add sign-in method sheet started this attempt: the
                        // sheet adds the Apple ID to the signed-in network; never a login
                        Log.i(TAG, "forwardSsoAddSignInReturn")
                        forwardSsoAddSignInReturn(this, SsoProvider.APPLE, u, MainActivity::class.java)
                        return
                    }
                    Log.i(TAG, "appleOAuthLogin")
                    appleOAuthLogin(u)
                } else if (isGoogleOAuthReturn(u)) {
                    // this build has no Play services: Google signs in through the
                    // browser (launchGoogleOAuth) and the api's callback returns here
                    if (app.device != null && ssoOAuthReturnRoute(
                            GoogleOAuthSession.attempts(this),
                            u.getQueryParameter("state"),
                        ) == SsoOAuthReturnRoute.ADD_SIGN_IN
                    ) {
                        // the add sign-in method sheet started this attempt: the sheet
                        // adds the Google account to the signed-in network; never a login
                        Log.i(TAG, "forwardSsoAddSignInReturn google")
                        forwardSsoAddSignInReturn(this, SsoProvider.GOOGLE, u, MainActivity::class.java)
                        return
                    }
                    Log.i(TAG, "googleOAuthLogin")
                    googleOAuthLogin(u)
                } else if (browserSignIn != null) {
                    // Microsoft's and X's returns, the sdk's browser flow
                    // (ur://oauth/microsoft, ur://oauth/x)
                    if (app.device != null && browserSignInReturnRoute(
                            browserSignIn,
                            browserSignInStore(this, browserSignIn),
                            u.getQueryParameter("state"),
                        ) == SsoOAuthReturnRoute.ADD_SIGN_IN
                    ) {
                        // the add sign-in method sheet started this attempt: the sheet adds
                        // the account to the signed-in network; never a login
                        Log.i(TAG, "forwardBrowserAddSignInReturn ${browserSignIn.authJwtType}")
                        forwardBrowserAddSignInReturn(this, browserSignIn, u, MainActivity::class.java)
                        return
                    }
                    Log.i(TAG, "browserOAuthLogin ${browserSignIn.authJwtType}")
                    browserOAuthLogin(browserSignIn, u)
                } else if (u.scheme == "ur" && u.host == "bittensor-sign-message") {
                    // a WalletConnect bridge return is judged by its waiting session
                    // (message, purpose, address, expiry); with none waiting it is a
                    // pre-helper return, handled as before
                    val action = bittensorReturnAction(u.toString(), System.currentTimeMillis())
                    val addReturn = bittensorAddReturn(action)
                    if (addReturn != null && app.device != null) {
                        // Settings' add sign-in method sheet started this session: the
                        // sheet adds the wallet to the signed-in network; never a login
                        Log.i(TAG, "forwardBittensorAddSignInReturn")
                        forwardBittensorAddSignInReturn(this, addReturn, MainActivity::class.java)
                        return
                    }
                    val consentReturn = snConsentReturn(action)
                    if (consentReturn != null && app.device != null) {
                        // the Earnings screen's payout consent waits for this session: the
                        // screen submits a signed consent, and a refused return (forged or
                        // mismatched) only brings it back to the wait; never a login
                        Log.i(TAG, "forwardSnConsentReturn")
                        forwardSnConsentReturn(this, consentReturn, MainActivity::class.java)
                        return
                    }
                    val top200Return = top200WalletReturn(action)
                    if (top200Return != null && app.device != null) {
                        // the Top 200 screen waits for this session, as Earnings does for the
                        // consent's; never a login
                        Log.i(TAG, "forwardTop200WalletReturn")
                        forwardTop200WalletReturn(this, top200Return, MainActivity::class.java)
                        return
                    }
                    val bridgeUri = when (action) {
                        BittensorReturnAction.Legacy -> u
                        is BittensorReturnAction.Proven -> bittensorProofUri(action.proof)
                        is BittensorReturnAction.Failed -> bittensorFailureUri(action, bittensorRefusalMessage(action))
                    }
                    if (bridgeUri.getQueryParameter("purpose") == BITTENSOR_SIGN_PURPOSE_CONNECT && action == BittensorReturnAction.Legacy) {
                        // the earnings screen's wallet connect always starts a waiting session, and
                        // its return goes on only as that session proved or refused it: a connect
                        // return no session waited for is dropped
                        Log.i(TAG, "wallet connect return without a waiting session: dropped")
                        return
                    }
                    if (bridgeUri.getQueryParameter("purpose") == BITTENSOR_SIGN_PURPOSE_CONNECT && app.device != null) {
                        // the earnings screen's wallet connect: the main activity owns that flow
                        Log.i(TAG, "forwardWalletConnectToMain")
                        forwardWalletConnectToMain(bridgeUri)
                        return
                    }
                    Log.i(TAG, "bittensorSignMessageLogin")
                    // a sign-in its waiting session proved is the app's own; a return no
                    // session waited for asks before it signs in (signInFromLink)
                    bittensorSignMessageLogin(bridgeUri, startedByApp = action is BittensorReturnAction.Proven)
                } else if (Top200Bindings.isSignLink(u.scheme, u.host, u.path)) {
                    // Earnings › Top 200 › Sign fleet binding: the link only fills the screen's
                    // field and never signs; one that arrives while signed out is dropped
                    if (app.device != null) {
                        Log.i(TAG, "forwardTop200SignLink")
                        forwardTop200SignLink(this, Top200Bindings.linkBindingParameter(u.encodedQuery), MainActivity::class.java)
                        return
                    }
                    Log.i(TAG, "top200 sign link while signed out: dropped")
                } else if (SectionLinks.deliver(u.toString())) {
                    // one of the app's sections (Q-UI-34): signed out, it waits for the sign-in
                    if (app.device != null) {
                        navigateToMain()
                        return
                    }
                } else if ((u.scheme == "https" && u.host == "ur.io" && u.path == "/c") || u.scheme == "ur") {
                    Log.i(TAG, "createWithUri")
                    createWithUri(u)
                }
            }

        } else if (app.device != null) {
            navigateToMain()
            return
        } else if (app.deviceManager.canRefer) {
            // fresh install, async check the install referrer
            // see https://developer.android.com/google/play/installreferrer/library

        }

        // this is so overlays don't get cut by top bar and bottom drawer
        // WindowCompat.setDecorFitsSystemWindows(window, false)

        // fixme use a custom view to show up/down statistics and hot linpath spark

        // the theme again, now that the state the setting is read from is ready
        AppAppearance.apply(this)

        setContent {
            URNetworkTheme {
                LoginNavHost(
                    loginViewModel,
                    promptAccountSwitch = promptAccountSwitch,
                    targetJwt = targetJwt,
                    targetLoginRequest = targetLoginRequest,
                    currentNetworkName = currentNetworkName,
                    promptLinkSignIn = promptLinkSignIn,
                    linkNetworkName = linkNetworkName,
                    startInstantCreate = startInstantCreate,
                    isLoadingAuthCode = isLoadingAuthCode,
                    welcomeOverlayVisible = welcomeOverlayVisible,
                    referralCode = referralCode,
                    activityResultSender = activityResultSender,
                    walletCreateNetworkParams = walletCreateNetworkParams,
                    jwtCreateNetworkParams = jwtCreateNetworkParams
                )
            }
        }
    }

    fun navigateToMain() {
        OpenMainScreens.showOrStart(this, Intent(this, MainActivity::class.java), ::mainScreenRefused)
    }

    /**
     * The system's refusal of a start of the main screen, logged: the
     * starts below run once the startup has restored the device or a
     * sign-in has ended, by when the user may have left (ActivityStart).
     * This screen still finishes, and the next launch, which begins here,
     * shows the main screen.
     */
    private fun mainScreenRefused(error: RuntimeException) {
        Log.w(TAG, "[login]the system refused the main screen's start: $error")
    }


    private fun createWithUri(uri: Uri) {

        val app = app ?: return

        val queryParameters = mutableMapOf<String, String>()
        for (name in uri.queryParameterNames) {
            uri.getQueryParameter(name)?.let {
                queryParameters[name] = it
            }
        }
        val authCode = queryParameters.remove("auth_code")
        val guest = hasTruthyQueryParameter(uri, "guest")
        val upgradeSuccess = hasTruthyQueryParameter(uri, "subscription")
        referralCode = queryParameters.remove("bonus")
        targetUrl = queryParameters.remove("target")

        defaultLocation = linkLocationName(uri.queryParameterNames)

        // an invitation to a Team: its page opens in the app, once someone is signed in
        com.bringyour.network.ui.account.team.TeamInviteLinks.deliver(uri)

        // a campaign email landing link: park the in-app destination (and the
        // feedback pre-fill) for MainNavHost, then continue the normal entry
        com.bringyour.network.analytics.OnboardingLink.parse(uri)?.let { link ->
            app.widgetRoute.value = link.route
            link.feedbackPrefill?.let { app.pendingFeedbackPrefill.value = it }
        }

        if (defaultLocation != null) {
            defaultLocation = defaultLocation?.removeSuffix("=")
        }

        val localState = app.asyncLocalState

        if (authCode != null) {

            isLoadingAuthCode = true

            val args = AuthCodeLoginArgs()
            args.authCode = authCode

            val request = app.beginLoginRequest() ?: return
            request.api.authCodeLogin(args) { result, err ->

                // a refused code has its error and no jwt
                val loginJwt = result?.takeIf { it.error == null }?.jwt?.takeIf(String::isNotEmpty)

                if (err == null && loginJwt != null) {

                    app.dispatchLoginResult(request) {
                        // a link from outside the app: asks before it signs in
                        signInFromLink(
                            request = request,
                            byJwt = loginJwt,
                            startedByApp = false,
                            invalidMessage = getString(R.string.auth_code_error),
                        )
                    }

                } else {
                    // the session limit says what to do on the sign-in screen's
                    // error line; any other failure shows nothing here, as before
                    val sessionLimitMessage = signInErrorMessage(this@LoginActivity, result?.error?.code, null)
                        // a code the sign-in may have used: ask for a new one (AND-10)
                        ?: signInUnknownOutcomeLine(err, getString(R.string.auth_code_outcome_unknown))
                    app.dispatchLoginResult(request) {
                        isLoadingAuthCode = false
                        sessionLimitMessage?.let { loginViewModel.setLoginError(it) }
                    }
                    Log.i(TAG, "authCodeLogin: error: ${result?.error?.message ?: err?.message}")
                }

            } ?: run {
                isLoadingAuthCode = false
            }

        } else if (guest) {
            // guest accounts are gone. the same request now mints a permanent
            // seedphrase-backed account, so a "?guest" link offers the instant
            // account screen (which shows the generated seedphrase) instead of
            // creating one silently and discarding the only credential for it
            if (localState != null) {
                localState.parseByJwt { jwt, success ->
                    lifecycleScope.launch {
                        if (success && jwt != null) {
                            setLinksAndStartMain(targetUrl, defaultLocation)
                        } else {
                            Log.i(TAG, "guest link: no local byJwt, offering instant account")
                            startInstantCreate = true
                        }
                    }
                }
            } else {
                startInstantCreate = true
            }

        } else if (upgradeSuccess) {
            upgradeSubscriptionSuccessStartMain()
        } else if (app.device != null) {
            setLinksAndStartMain(targetUrl, defaultLocation)
        }
    }

    // the earnings screen asked the ur.io bridge to sign a wallet-connect challenge;
    // the main activity owns the earnings view model, so hand the signed result over
    private fun forwardWalletConnectToMain(uri: Uri) {
        val errorCode = uri.getQueryParameter("errorCode")
        val errorMessage = uri.getQueryParameter("errorMessage")
        val address = uri.getQueryParameter("address")
        val signature = uri.getQueryParameter("signature")
        val message = uri.getQueryParameter("message")

        val intent = Intent(this@LoginActivity, MainActivity::class.java)
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_TASK_ON_HOME)
        if (errorCode == null && !address.isNullOrEmpty() && !signature.isNullOrEmpty() && !message.isNullOrEmpty()) {
            intent.putExtra(SnWalletConnectExtras.ADDRESS, address)
            intent.putExtra(SnWalletConnectExtras.SIGNATURE, signature)
            intent.putExtra(SnWalletConnectExtras.MESSAGE, message)
        } else {
            Log.i(TAG, "wallet connect: error: code=$errorCode")
            intent.putExtra(SnWalletConnectExtras.ERROR, errorMessage ?: getString(R.string.login_error))
        }
        OpenMainScreens.showOrStart(this@LoginActivity, intent, ::mainScreenRefused, browserReturn = true)
    }

    // handles the return from Sign in with Apple (LoginUtils.kt: Apple's web
    // flow in a Custom Tab, posted to the api's /auth/apple/callback, which
    // redirects here): ur://oauth/apple?state=<state>&id_token=<identity token>[&code=…&user=…]
    // or ur://oauth/apple?state=<state>&error=<message>
    private fun appleOAuthLogin(uri: Uri) {
        val app = app ?: return

        val authJwt = uri.getQueryParameter("id_token")
        val state = uri.getQueryParameter("state")
        val error = uri.getQueryParameter("error")
        val provider = AUTH_JWT_TYPE_APPLE

        // the attempt this round trip belongs to: a fresh state per launch, consumed
        // here, so a stale or forged return cannot sign anyone in. A return for
        // another state (a stray or replayed one) is not this attempt's: it is
        // ignored, and the attempt in flight keeps waiting for its own
        val pending = when (val taken = AppleOAuthSession.take(this, state)) {
            is SsoOAuthTake.Taken -> taken.pending
            SsoOAuthTake.Expired -> {
                Log.i(TAG, "appleOAuthLogin: the attempt expired")
                loginViewModel.setLoginError(getString(R.string.login_error))
                return
            }
            SsoOAuthTake.NotThisAttempt -> {
                Log.i(TAG, "appleOAuthLogin: not this attempt's return; ignored")
                return
            }
        }
        if (error != null || authJwt.isNullOrEmpty()) {
            // whether the return named an error: its text is the provider's own
            Log.i(TAG, "appleOAuthLogin: refused, error named: ${error != null}")
            loginViewModel.setLoginError(signInRefusalLine(error, getString(R.string.login_error)))
            return
        }
        // the token must carry the nonce this launch asked Apple for
        val claims = ssoJwtPayload(authJwt)
        if (claims == null || claims.optString("nonce") != pending.nonce) {
            Log.i(TAG, "appleOAuthLogin: nonce mismatch")
            loginViewModel.setLoginError(getString(R.string.login_error))
            return
        }
        val email = claims.optString("email").ifEmpty { "" }
        // the name Apple sends with the first authorization only
        val appleUserName = appleOAuthUserName(uri.getQueryParameter("user"))

        isLoadingAuthCode = true

        val args = AuthLoginArgs()
        args.authJwt = authJwt
        args.authJwtType = provider

        val request = app.beginLoginRequest() ?: return
        request.api.authLogin(args) { result, err ->
            app.dispatchLoginResult(request) {
                val resultError = result?.error
                val networkJwt = if (err == null && resultError == null) {
                    result?.network?.byJwt?.takeIf(String::isNotEmpty)
                } else {
                    null
                }
                if (networkJwt != null) {
                    welcomeThenAuthClientAndFinish(
                        request = request,
                        byJwt = networkJwt,
                        ownSignIn = true,
                        callback = { finishError ->
                            if (finishError != null) {
                                Log.i(TAG, "authClientAndFinish error: $finishError")
                            }
                            isLoadingAuthCode = false
                        },
                    )
                    return@dispatchLoginResult
                }
                lifecycleScope.launch {
                    if (!app.isCurrentLoginRequest(request)) return@launch
                    if (err != null) {
                        isLoadingAuthCode = false
                        loginViewModel.setLoginError(signInFailureMessage(this@LoginActivity, err, null, null, getString(R.string.login_error)))
                    } else if (resultError != null) {
                        isLoadingAuthCode = false
                        // the server's words, else the generic line; the session limit's own
                        loginViewModel.setLoginError(signInRefusalMessage(this@LoginActivity, resultError.code, resultError.message, getString(R.string.login_error)))
                    } else if (result == null) {
                        isLoadingAuthCode = false
                        loginViewModel.setLoginError(getString(R.string.login_error))
                    } else if (result?.authAllowed != null) {
                        val authAllowed = mutableListOf<String>()
                        for (i in 0 until result.authAllowed.len()) {
                            authAllowed.add(result.authAllowed.get(i))
                        }
                        isLoadingAuthCode = false
                        loginViewModel.setLoginError(getString(R.string.login_error_auth_allowed, authAllowed.joinToString(",")))
                    } else {
                        // a new user: continue into create network with the identity token
                        loginViewModel.setLoginError(null)
                        isLoadingAuthCode = false
                        jwtCreateNetworkParams = LoginCreateNetworkParams.LoginCreateAuthJwtParams(
                            authJwt = authJwt,
                            authJwtType = provider,
                            userName = (result.userName ?: "").ifEmpty { appleUserName },
                            userAuth = email,
                            referralCode = referralCode
                        )
                    }
                }
            }
        } ?: run {
            isLoadingAuthCode = false
        }
    }

    // handles the return from Google's browser sign-in (LoginUtils.kt: Google's
    // code flow in a Custom Tab, exchanged by the api's /auth/google/callback,
    // which redirects here): ur://oauth/google?state=<state>&id_token=<identity token>
    // or ur://oauth/google?state=<state>&error=<message>
    private fun googleOAuthLogin(uri: Uri) {
        val app = app ?: return
        val provider = SsoProvider.GOOGLE

        // a fresh state per launch, consumed here, and the token must carry the
        // nonce this launch asked for, so a stale or forged return signs no one
        // in; a return for another state leaves the attempt in flight waiting
        val outcome = ssoLoginOutcome(provider, GoogleOAuthSession.attempts(this), ssoOAuthReturn(uri)) { idToken ->
            ssoJwtPayload(idToken)?.optString("nonce")
        }
        val authJwt = when (outcome) {
            is SsoLoginOutcome.SignIn -> outcome.authJwt
            is SsoLoginOutcome.Failed -> {
                Log.i(TAG, "googleOAuthLogin: refused, error named: ${outcome.error != null}")
                loginViewModel.setLoginError(signInRefusalLine(outcome.error, getString(R.string.login_error)))
                return
            }
            SsoLoginOutcome.NoAttempt -> {
                // not this attempt's return (a stray or replayed one): the attempt
                // in flight keeps waiting for its own, and nothing is shown
                Log.i(TAG, "googleOAuthLogin: not this attempt's return; ignored")
                return
            }
        }
        val claims = ssoJwtPayload(authJwt)
        val email = claims?.optString("email") ?: ""
        val googleUserName = claims?.optString("name") ?: ""

        isLoadingAuthCode = true

        val args = AuthLoginArgs()
        args.authJwt = authJwt
        args.authJwtType = provider.authJwtType

        val request = app.beginLoginRequest() ?: return
        request.api.authLogin(args) { result, err ->
            app.dispatchLoginResult(request) {
                val resultError = result?.error
                val networkJwt = if (err == null && resultError == null) {
                    result?.network?.byJwt?.takeIf(String::isNotEmpty)
                } else {
                    null
                }
                if (networkJwt != null) {
                    welcomeThenAuthClientAndFinish(
                        request = request,
                        byJwt = networkJwt,
                        ownSignIn = true,
                        callback = { finishError ->
                            if (finishError != null) {
                                Log.i(TAG, "authClientAndFinish error: $finishError")
                            }
                            isLoadingAuthCode = false
                        },
                    )
                    return@dispatchLoginResult
                }
                lifecycleScope.launch {
                    if (!app.isCurrentLoginRequest(request)) return@launch
                    if (err != null) {
                        isLoadingAuthCode = false
                        loginViewModel.setLoginError(signInFailureMessage(this@LoginActivity, err, null, null, getString(R.string.login_error)))
                    } else if (resultError != null) {
                        isLoadingAuthCode = false
                        // the server's words, else the generic line; the session limit's own
                        loginViewModel.setLoginError(signInRefusalMessage(this@LoginActivity, resultError.code, resultError.message, getString(R.string.login_error)))
                    } else if (result == null) {
                        isLoadingAuthCode = false
                        loginViewModel.setLoginError(getString(R.string.login_error))
                    } else if (result.authAllowed != null) {
                        val authAllowed = mutableListOf<String>()
                        for (i in 0 until result.authAllowed.len()) {
                            authAllowed.add(result.authAllowed.get(i))
                        }
                        isLoadingAuthCode = false
                        loginViewModel.setLoginError(getString(R.string.login_error_auth_allowed, authAllowed.joinToString(",")))
                    } else {
                        // a new user: continue into create network with the identity token
                        loginViewModel.setLoginError(null)
                        isLoadingAuthCode = false
                        jwtCreateNetworkParams = LoginCreateNetworkParams.LoginCreateAuthJwtParams(
                            authJwt = authJwt,
                            authJwtType = provider.authJwtType,
                            userName = (result.userName ?: "").ifEmpty { googleUserName },
                            userAuth = email,
                            referralCode = referralCode
                        )
                    }
                }
            }
        } ?: run {
            isLoadingAuthCode = false
        }
    }

    // handles the return of the sdk's browser sign-in, Sign in with Microsoft
    // or with X (LoginUtils.kt: in a Custom Tab, through the api's
    // /auth/<provider>/callback, which redirects here):
    // ur://oauth/<provider>?state=<state>&id_token=<identity token>
    // or ur://oauth/<provider>?state=<state>&error=<message>
    private fun browserOAuthLogin(provider: BrowserSignInProvider, uri: Uri) {
        val app = app ?: return

        // the sdk takes the return only for this login's attempt (its state, the
        // token's nonce and its age): a stray return leaves the attempt waiting
        // and shows nothing, nor does a cancel
        val authJwt = when (val outcome = finishBrowserSignIn(provider, browserSignInStore(this, provider), uri.toString(), SSO_OAUTH_PURPOSE_LOGIN)) {
            is BrowserSignInOutcome.SignIn -> outcome.idToken
            is BrowserSignInOutcome.Failed -> {
                loginViewModel.setLoginError(outcome.message ?: getString(outcome.messageRes))
                return
            }
            BrowserSignInOutcome.Ignored -> return
        }
        val email = browserSignInEmail(authJwt)
        val tokenUserName = ssoJwtPayload(authJwt)?.optString("name") ?: ""
        val authJwtType = provider.authJwtType

        isLoadingAuthCode = true

        val args = AuthLoginArgs()
        args.authJwt = authJwt
        args.authJwtType = authJwtType

        val request = app.beginLoginRequest() ?: return
        request.api.authLogin(args) { result, err ->
            app.dispatchLoginResult(request) {
                val resultError = result?.error
                val networkJwt = if (err == null && resultError == null) {
                    result?.network?.byJwt?.takeIf(String::isNotEmpty)
                } else {
                    null
                }
                if (networkJwt != null) {
                    welcomeThenAuthClientAndFinish(
                        request = request,
                        byJwt = networkJwt,
                        ownSignIn = true,
                        callback = { finishError ->
                            if (finishError != null) {
                                Log.i(TAG, "authClientAndFinish error: $finishError")
                            }
                            isLoadingAuthCode = false
                        },
                    )
                    return@dispatchLoginResult
                }
                lifecycleScope.launch {
                    if (!app.isCurrentLoginRequest(request)) return@launch
                    if (err != null) {
                        isLoadingAuthCode = false
                        loginViewModel.setLoginError(signInFailureMessage(this@LoginActivity, err, null, null, getString(R.string.login_error)))
                    } else if (resultError != null) {
                        isLoadingAuthCode = false
                        // the server's words, else the generic line; the session limit's own
                        loginViewModel.setLoginError(signInRefusalMessage(this@LoginActivity, resultError.code, resultError.message, getString(R.string.login_error)))
                    } else if (result == null) {
                        isLoadingAuthCode = false
                        loginViewModel.setLoginError(getString(R.string.login_error))
                    } else if (result.authAllowed != null) {
                        val authAllowed = mutableListOf<String>()
                        for (i in 0 until result.authAllowed.len()) {
                            authAllowed.add(result.authAllowed.get(i))
                        }
                        isLoadingAuthCode = false
                        loginViewModel.setLoginError(getString(R.string.login_error_auth_allowed, authAllowed.joinToString(",")))
                    } else {
                        // a new user: continue into create network with the identity
                        // token; a new X account's network name starts with the api's
                        // suggestion from the X handle
                        loginViewModel.setLoginError(null)
                        isLoadingAuthCode = false
                        jwtCreateNetworkParams = LoginCreateNetworkParams.LoginCreateAuthJwtParams(
                            authJwt = authJwt,
                            authJwtType = authJwtType,
                            userName = (result.userName ?: "").ifEmpty { tokenUserName },
                            userAuth = email,
                            referralCode = referralCode,
                            networkName = browserSignInNetworkName(provider, result.networkName),
                        )
                    }
                }
            }
        } ?: run {
            isLoadingAuthCode = false
        }
    }

    // handles the redirect back from the ur.io wallet-connect bittensor sign message flow
    // ur://bittensor-sign-message?address=<ss58>&signature=<0xhex>&message=...&purpose=...
    // or ur://bittensor-sign-message?errorCode=-1&errorMessage=...
    private fun bittensorSignMessageLogin(uri: Uri, startedByApp: Boolean) {
        val app = app ?: return

        val errorCode = uri.getQueryParameter("errorCode")
        val errorMessage = uri.getQueryParameter("errorMessage")
        val address = uri.getQueryParameter("address")
        val signature = uri.getQueryParameter("signature")
        val message = uri.getQueryParameter("message")
        val purpose = uri.getQueryParameter("purpose")

        if (errorCode != null || address.isNullOrEmpty() || signature.isNullOrEmpty() ||
            message.isNullOrEmpty() ||
            (purpose != BITTENSOR_SIGN_PURPOSE_LOGIN && purpose != BITTENSOR_SIGN_PURPOSE_CREATE)
        ) {
            Log.i(TAG, "bittensorSignMessageLogin: error: code=$errorCode")
            loginViewModel.setLoginError(errorMessage ?: getString(R.string.login_error))
            return
        }

        isLoadingAuthCode = true

        val args = AuthLoginArgs()
        val walletAuth = WalletAuthArgs()

        walletAuth.blockchain = "TAO"
        walletAuth.publicKey = address
        walletAuth.message = message
        walletAuth.signature = signature

        if (purpose == BITTENSOR_SIGN_PURPOSE_CREATE) {
            loginViewModel.setLoginError(null)
            walletCreateNetworkParams = LoginCreateNetworkParams.LoginCreateWalletParams(
                blockchain = "TAO",
                publicKey = address,
                signedMessage = message,
                signature = signature,
                referralCode = referralCode
            )
            isLoadingAuthCode = false
            return
        }

        args.walletAuth = walletAuth

        val request = app.beginLoginRequest() ?: return
        request.api.authLogin(args) { result, err ->
            app.dispatchLoginResult(request) {
                val resultError = result?.error
                val networkJwt = if (err == null && resultError == null) {
                    result?.network?.byJwt?.takeIf(String::isNotEmpty)
                } else {
                    null
                }
                if (networkJwt != null) {
                    signInFromLink(
                        request = request,
                        byJwt = networkJwt,
                        startedByApp = startedByApp,
                        invalidMessage = getString(R.string.login_error),
                    )
                    return@dispatchLoginResult
                }
                lifecycleScope.launch {
                    if (!app.isCurrentLoginRequest(request)) return@launch

                    if (err != null) {
                        isLoadingAuthCode = false
                        // a wallet sign-in whose outcome is unknown spent its challenge: sign again (AND-10)
                        loginViewModel.setLoginError(signInUnknownOutcomeLine(err, getString(R.string.wallet_sign_in_outcome_unknown))
                            ?: signInFailureMessage(this@LoginActivity, err, null, null, getString(R.string.login_error)))
                    } else if (resultError != null) {
                        isLoadingAuthCode = false
                        loginViewModel.setLoginError(signInFailureMessage(this@LoginActivity, null, resultError.code, resultError.message, getString(R.string.login_error)))
                    } else if (result?.walletAuth != null) {
                        loginViewModel.setLoginError(null)
                        val api = app.api
                        if (api == null) {
                            isLoadingAuthCode = false
                            loginViewModel.setLoginError(getString(R.string.login_error))
                            return@launch
                        }

                        if (uri.getQueryParameter("wallet") == BittensorWallets.WALLET_CONNECT) {
                            // a WalletConnect sign-in signs the create challenge with the same wallet
                            val opened = startBittensorBridgeProof(
                                this@LoginActivity,
                                api,
                                BittensorProofRequest(BittensorWallets.WALLET_CONNECT, BittensorWallets.PURPOSE_CREATE, address),
                            )
                            isLoadingAuthCode = false
                            if (!opened) {
                                loginViewModel.setLoginError(getString(R.string.login_error))
                            }
                            return@launch
                        }

                        requestBittensorChallenge(api, address)
                            .onSuccess { createMessage ->
                                isLoadingAuthCode = false
                                if (!launchBittensorSignMessage(
                                        this@LoginActivity,
                                        createMessage,
                                        BITTENSOR_SIGN_PURPOSE_CREATE
                                    )
                                ) {
                                    loginViewModel.setLoginError(getString(R.string.login_error))
                                }
                            }
                            .onFailure { challengeError ->
                                isLoadingAuthCode = false
                                Log.i(TAG, "unable to fetch create-network wallet challenge: $challengeError")
                                loginViewModel.setLoginError(getString(R.string.login_error))
                            }
                    } else {
                        isLoadingAuthCode = false
                        loginViewModel.setLoginError(getString(R.string.login_error))
                    }
                }
            }
        } ?: run {
            isLoadingAuthCode = false
        }
    }

    private fun hasTruthyQueryParameter(uri: Uri, name: String): Boolean {
        val queryName = uri.queryParameterNames.firstOrNull { it.equals(name, ignoreCase = true) }
            ?: return false
        val value = uri.getQueryParameter(queryName)
        return value == null || value.isBlank() || value.equals("true", ignoreCase = true) || value == "1"
    }

    private fun upgradeSubscriptionSuccessStartMain() {
        val intent = Intent(this@LoginActivity, MainActivity::class.java)
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_TASK_ON_HOME)

        intent.putExtra("UPGRADE_SUBSCRIPTION_SUCCESS", true)

        OpenMainScreens.showOrStart(this@LoginActivity, intent, ::mainScreenRefused, browserReturn = true)
    }

    private fun setLinksAndStartMain(
        targetUrl: String?,
        defaultLocation: String?
    ) {
        val intent = Intent(this@LoginActivity, MainActivity::class.java)
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_TASK_ON_HOME)
        MainLink(targetUrl, defaultLocation).putInto(intent)
        OpenMainScreens.showOrStart(this@LoginActivity, intent, ::mainScreenRefused)
    }

    /**
     * A sign-in a link brought, exchanged for [byJwt] (an auth code link's, or a
     * wallet return's). The sdk decides (SignInLinkPromptFor; owner 2026-12-18:
     * "Yes, add the confirm"): it signs in at once only for a sign-in the app
     * started itself ([startedByApp]) while signed out. A link from outside the
     * app asks first: "Sign in to <network>?" while signed out
     * (SignInLinkScreen), the switch prompt while signed in to another network.
     * Nothing is stored before the user agrees.
     *
     * The stored sign-in is read on the local state's own thread
     * (AsyncLocalState.getByJwt): on the main thread the read waited on the
     * local state's auth lock, which a write holds through its sync to disk.
     * The decision is applied back on the main thread while the login is
     * still current.
     */
    private fun signInFromLink(
        request: LoginRequest,
        byJwt: String,
        startedByApp: Boolean,
        invalidMessage: String,
    ) {
        val app = app ?: return
        val localState = app.asyncLocalState
        val decide: (String?) -> Unit = { storedByJwt ->
            app.dispatchLoginContinuation(request) {
                val prompt = Sdk.signInLinkPromptFor(storedByJwt ?: "", byJwt, startedByApp)
                when (prompt.action) {
                    Sdk.SignInLinkActionSameNetwork -> {
                        // already signed in to this network
                        isLoadingAuthCode = false
                        setLinksAndStartMain(
                            targetUrl = targetUrl,
                            defaultLocation = defaultLocation
                        )
                    }
                    Sdk.SignInLinkActionConfirmSwitch -> {
                        targetLoginRequest = request
                        targetJwt = byJwt
                        currentNetworkName = prompt.currentNetworkName
                        promptAccountSwitch = true
                        isLoadingAuthCode = false
                    }
                    Sdk.SignInLinkActionConfirmSignIn -> {
                        targetLoginRequest = request
                        targetJwt = byJwt
                        linkNetworkName = prompt.linkNetworkName
                        promptLinkSignIn = true
                        isLoadingAuthCode = false
                    }
                    Sdk.SignInLinkActionSignIn -> {
                        welcomeThenAuthClientAndFinish(
                            request = request,
                            byJwt = byJwt,
                            ownSignIn = startedByApp,
                            callback = { error ->
                                if (error != null) {
                                    Log.i(TAG, "authClientAndFinish error: $error")
                                }
                                isLoadingAuthCode = false
                            },
                        )
                    }
                    else -> {
                        Log.i(TAG, "signInFromLink: the link's sign-in cannot be used")
                        isLoadingAuthCode = false
                        loginViewModel.setLoginError(invalidMessage)
                    }
                }
            }
        }
        if (localState != null) {
            localState.getByJwt { storedByJwt, _ -> decide(storedByJwt) }
        } else {
            decide(null)
        }
    }

    /**
     * SignInLinkScreen's Sign in: signs in with the link's sign-in while its
     * request is still the current one.
     */
    fun acceptLinkSignIn(request: LoginRequest?, byJwt: String?) {
        val app = app ?: return
        promptLinkSignIn = false
        linkNetworkName = null
        if (request == null || byJwt.isNullOrEmpty() || !app.isCurrentLoginRequest(request)) {
            targetJwt = null
            targetLoginRequest = null
            return
        }
        isLoadingAuthCode = true
        welcomeThenAuthClientAndFinish(
            request = request,
            byJwt = byJwt,
            ownSignIn = false,
            callback = { error ->
                if (error != null) {
                    Log.i(TAG, "authClientAndFinish error: $error")
                }
                isLoadingAuthCode = false
            },
        )
    }

    /**
     * SignInLinkScreen's Cancel: the link's sign-in is dropped and the app
     * stays signed out, on the sign-in screen.
     */
    fun declineLinkSignIn() {
        promptLinkSignIn = false
        linkNetworkName = null
        targetJwt = null
        targetLoginRequest = null
    }

    /**
     * Plays the welcome animation the login screens play, then finishes into
     * the main activity. For the sign-ins that complete here (an auth code
     * link, the Apple and bittensor returns) instead of on a screen that has
     * its own overlay; a failed finish takes the overlay down for the retry.
     */
    private fun welcomeThenAuthClientAndFinish(
        request: LoginRequest,
        byJwt: String,
        // the end of an attempt this app started, never a link's sign-in (MainApplication.authenticateOwnSignIn)
        ownSignIn: Boolean,
        callback: (String?) -> Unit,
    ) {
        val app = app ?: run {
            callback(getString(R.string.login_client_error))
            return
        }
        val completed: (LoginClientCompletion) -> Unit = { completion ->
            lifecycleScope.launch(Dispatchers.Main) {
                if (!app.ownsLoginRequest(request)) return@launch
                if (completion is LoginClientCompletion.Failed) {
                    welcomeOverlayVisible = false
                    // the session limit says what to do on the sign-in screen's error line
                    signInClientFailureMessage(app, completion)?.let { loginViewModel.setLoginError(it) }
                    callback(completion.message ?: getString(R.string.login_client_error))
                    return@launch
                }
                welcomeOverlayVisible = true
                delay(2250)
                if (!app.isCurrentLoginRequest(request)) return@launch
                finishAuthenticatedLogin()
                callback(null)
            }
        }
        if (ownSignIn) {
            app.authenticateOwnSignIn(request, byJwt, newNetwork = false, completed)
        } else {
            app.authenticateNetworkSession(request, byJwt, newNetwork = false, completed)
        }
    }

    // LoginStartupState is already Ready before either method is called. The
    // Activity owns only animation/navigation; if it is destroyed, a fresh
    // LoginActivity observes app.device in onCreate and enters MainActivity.
    fun finishAuthenticatedLoginAfterWelcome(request: LoginRequest) {
        lifecycleScope.launch(Dispatchers.Main) {
            delay(2750)
            if (app?.isCurrentLoginRequest(request) == true) finishAuthenticatedLogin()
        }
    }

    fun finishAuthenticatedLoginNow(request: LoginRequest) {
        lifecycleScope.launch(Dispatchers.Main) {
            if (app?.isCurrentLoginRequest(request) == true) finishAuthenticatedLogin()
        }
    }

    private fun finishAuthenticatedLogin() {
        val intent = Intent(this@LoginActivity, MainActivity::class.java)
        // a link signs in over the main screen of whoever was signed in: that one goes (MainScreens)
        intent.setFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_TASK_ON_HOME
        )
        intent.putExtra("ANIMATE_IN", true)

        MainLink(targetUrl, defaultLocation).putInto(intent)
        targetUrl = null
        defaultLocation = null

        ActivityStart.start(this@LoginActivity, intent, ::mainScreenRefused)

        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            overridePendingTransition(0, 0)
        }

        finish()
    }

}

// saved when the instance was saved before its creation continued (LoginActivity.onCreate)
private const val STATE_CREATION_PENDING = "login_creation_pending"
