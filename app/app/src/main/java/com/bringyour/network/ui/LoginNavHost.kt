package com.bringyour.network.ui

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.bringyour.network.LoginClientCompletion
import com.bringyour.network.LoginRequest
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.account.SignInClientLimitOffer
import com.bringyour.network.ui.components.DialogAnchor
import com.bringyour.network.ui.components.LocalDialogAnchor
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.recordDialogAnchor
import com.bringyour.network.ui.components.rememberWindowLayout
import com.bringyour.network.ui.components.overlays.FullScreenOverlay
import com.bringyour.network.ui.components.overlays.WelcomeAnimatedOverlayLogin
import com.bringyour.network.ui.login.AuthCodeLoadingScreen
import com.bringyour.network.ui.login.CreateNetworkInstant
import com.bringyour.network.ui.login.CreateNetworkInstantViewModel
import com.bringyour.network.ui.login.FinishSigningInOffer
import com.bringyour.network.ui.login.LoginCreateNetwork
import com.bringyour.network.ui.login.LoginCreateNetworkParams
import com.bringyour.network.ui.connection_region.CantReachRegionPrompt
import com.bringyour.network.ui.login.LoginInitial
import com.bringyour.network.ui.login.LoginPassword
import com.bringyour.network.ui.login.LoginPasswordReset
import com.bringyour.network.ui.login.LoginPasswordResetAfterSend
import com.bringyour.network.ui.login.LoginVerify
import com.bringyour.network.ui.login.LoginViewModel
import com.bringyour.network.ui.login.SeedphraseDisplayScreen
import com.bringyour.network.ui.login.SignInNotice
import com.bringyour.network.ui.login.NetworkSwitchScreen
import com.bringyour.network.ui.account.team.TeamRepairPage
import com.bringyour.network.ui.login.SignInLinkScreen
import com.bringyour.network.ui.login.SignInNoticeAlert
import com.bringyour.network.ui.login.DeletedNetworkScreen
import com.bringyour.network.ui.login.DeletedNetworkViewModel
import com.bringyour.network.ui.login.SwitchAccountScreen
import com.bringyour.network.ui.login.TeamSignInHost
import com.bringyour.network.ui.login.VerifySendError
import com.bringyour.network.ui.login.signInClientFailureMessage
import com.bringyour.network.ui.login.switchesNetwork
import com.bringyour.network.ui.login.toWalletCreateBundle
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.shared.viewmodels.OverlayViewModel
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LoginNavHost(
    loginViewModel: LoginViewModel,
    promptAccountSwitch: Boolean,
    currentNetworkName: String? = null,
    // "Sign in to <network>?" for a sign-in a link brought from outside the
    // app while signed out (SignInLinkScreen), with the network it names;
    // targetJwt and targetLoginRequest are its sign-in
    promptLinkSignIn: Boolean = false,
    linkNetworkName: String? = null,
    targetJwt: String? = null,
    targetLoginRequest: LoginRequest? = null,
    startInstantCreate: Boolean = false,
    isLoadingAuthCode: Boolean,
    // the entrance animation for a sign-in that completes in the activity (an
    // auth code link, the Apple or bittensor return) rather than on a screen
    welcomeOverlayVisible: Boolean = false,
    referralCode: String?,
    activityResultSender: ActivityResultSender?,
    walletCreateNetworkParams: LoginCreateNetworkParams.LoginCreateWalletParams? = null,
    jwtCreateNetworkParams: LoginCreateNetworkParams.LoginCreateAuthJwtParams? = null,
    overlayViewModel: OverlayViewModel = hiltViewModel()
) {
    val navController = rememberNavController()

    var switchAccount by remember { mutableStateOf(promptAccountSwitch) }

    LaunchedEffect(promptAccountSwitch) {
        if (promptAccountSwitch) {
            switchAccount = true
        }
    }

    // why the sdk signed the user out, when it trusts the cause (another device
    // signed this session out): taken from the app once, by the sign-in screen
    // the user sees (started), and kept across an activity recreate until the
    // user closes it
    val signInNotices = (LocalContext.current.applicationContext as? MainApplication)?.signInNotices
    val lifecycleOwner = LocalLifecycleOwner.current
    var signInNotice by rememberSaveable { mutableStateOf<SignInNotice?>(null) }
    var leftTeam by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(signInNotices, lifecycleOwner) {
        val notices = signInNotices ?: return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            notices.waiting.collect { waiting ->
                if (waiting != null) {
                    leftTeam = notices.leftTeam
                    notices.take()?.let { signInNotice = it }
                }
            }
        }
    }

    // an account or a team that is gone and whose data this phone still has:
    // its page stands in place of the sign-in screens until the person erased
    // it or put it off. Over an account that is signed in, a switch comes first
    val deletedNetworks: DeletedNetworkViewModel = hiltViewModel()
    val deletedNetwork = deletedNetworks.page?.shown()?.takeIf { it.shows && currentNetworkName.isNullOrEmpty() }
    LaunchedEffect(deletedNetwork == null, signInNotice) {
        if (deletedNetwork != null && signInNotice == SignInNotice.NetworkDeleted) signInNotice = null
    }

    val teamSignIn = (LocalContext.current.applicationContext as? MainApplication)?.teamSignIn
    val teamRepair = teamSignIn?.repair?.collectAsState()?.value?.controller

    // a new recovery phrase whose account was signed out before the person had
    // saved it, which is the only way back in. Not over an account that is
    // signed in, nor over the way to another of the person's networks
    val phraseApplication = LocalContext.current.applicationContext as? MainApplication
    val leftSeedphrases = phraseApplication?.seedphraseActions?.left?.collectAsState()?.value.orEmpty()
    val switching = phraseApplication?.networkSwitch?.collectAsState()?.value != null
    val leftSeedphrase = leftSeedphrases.firstOrNull().takeIf { currentNetworkName.isNullOrEmpty() && !switching }

    // the window's size class and fold, for the sign-in screens, their sheets
    // and dialogs (ui/components/AdaptiveLayout.kt), and the touch each dialog
    // and sheet is opened from, so beside a fold it opens on that touch's side
    val dialogAnchor = remember { DialogAnchor() }
    CompositionLocalProvider(
        LocalWindowLayout provides rememberWindowLayout(),
        LocalDialogAnchor provides dialogAnchor,
    ) {
        Box(
           modifier = Modifier.fillMaxSize().recordDialogAnchor(dialogAnchor)
        ) {
            TeamSignInHost(loginViewModel.setLoginError)

            if (isLoadingAuthCode) {
                AuthCodeLoadingScreen()
            } else if (switchesNetwork(loginViewModel.setLoginError)) {
                NetworkSwitchScreen()
            } else if (teamSignIn != null && teamRepair != null) {
                // an Owner whom their Team's own provider keeps out: its page alone
                TeamRepairPage(teamRepair, onClose = { teamSignIn.closeRepair() })
            } else if (deletedNetwork != null) {
                DeletedNetworkScreen(deletedNetwork, deletedNetworks::erase, deletedNetworks::dismiss)
            } else {

                // a new account's saved token without a device client: Finish
                // signing in retries only its client step (owner decision 10)
                FinishSigningInOffer()

                if (switchAccount && !currentNetworkName.isNullOrEmpty()) {
                    SwitchAccountScreen(
                        currentNetworkName = currentNetworkName,
                        targetJwt = targetJwt,
                        request = targetLoginRequest,
                        setSwitchAccount = { switchAccount = it },
                        setLoginError = loginViewModel.setLoginError,
                    )
                } else if (promptLinkSignIn && !linkNetworkName.isNullOrEmpty()) {
                    SignInLinkScreen(
                        linkNetworkName = linkNetworkName,
                        targetJwt = targetJwt,
                        request = targetLoginRequest,
                    )
                } else {
                    NavHost(
                        navController = navController,
                        startDestination = "login-initial",
                        enterTransition = { slideInHorizontally(
                            initialOffsetX = { fullWidth -> fullWidth },
                            animationSpec = tween(durationMillis = 300)
                        ) + fadeIn(animationSpec = tween(300)
                        ) },
                        exitTransition = {
                            ExitTransition.None
                        },
                        popEnterTransition = {
                            fadeIn(animationSpec = tween(300))
                        },
                        popExitTransition = {
                            slideOutHorizontally(
                                targetOffsetX = { fullWidth -> fullWidth },
                                animationSpec = tween(durationMillis = 300)
                            )
                        }
                    ) {

                        composable("login-initial") {
                            LoginInitial(
                                navController,
                                loginViewModel,
                                activityResultSender
                            )
                        }

                        composable("login-password/{userAuth}") { backStackEntry ->

                            val userAuth = backStackEntry.arguments?.getString("userAuth") ?: ""

                            LoginPassword(
                                userAuth,
                                navController
                            )
                        }

                        composable("create-network/{userAuth}") { backStackEntry ->

                            val userAuth = backStackEntry.arguments?.getString("userAuth") ?: ""

                            val createNetworkParams = LoginCreateNetworkParams.LoginCreateUserAuthParams(
                                userAuth = userAuth,
                                referralCode = referralCode
                            )

                            LoginCreateNetwork(
                                createNetworkParams,
                                navController
                            )
                        }

                        composable("create-network/{blockchain}/{walletAddress}/{signedMessage}/{signature}") { backStackEntry ->

                            val blockchain = backStackEntry.arguments?.getString("blockchain") ?: ""
                            val walletAddress = backStackEntry.arguments?.getString("walletAddress") ?: ""
                            val signedMessage = backStackEntry.arguments?.getString("signedMessage") ?: ""
                            val signature = backStackEntry.arguments?.getString("signature") ?: ""

                            val createNetworkParams = LoginCreateNetworkParams.LoginCreateWalletParams(
                                blockchain = blockchain,
                                publicKey = walletAddress,
                                signedMessage = signedMessage,
                                signature = signature,
                                referralCode = referralCode
                            )

                            LoginCreateNetwork(
                                createNetworkParams,
                                navController
                            )
                        }

                        composable("create-network-wallet/{bundle}") { backStackEntry ->

                            val bundleArg = backStackEntry.arguments?.getString("bundle") ?: ""
                            val walletBundle = bundleArg.toWalletCreateBundle()

                            if (walletBundle == null) {
                                // invalid/corrupted bundle - don't strand the user on a
                                // create-network screen with blank, unusable wallet params
                                LaunchedEffect(Unit) {
                                    navController.popBackStack()
                                }
                            } else {
                                val createNetworkParams = LoginCreateNetworkParams.LoginCreateWalletParams(
                                    blockchain = walletBundle.blockchain,
                                    publicKey = walletBundle.publicKey,
                                    signedMessage = walletBundle.signedMessage,
                                    signature = walletBundle.signature,
                                    referralCode = referralCode,
                                    manualWalletId = walletBundle.manualWalletId,
                                )

                                LoginCreateNetwork(
                                    createNetworkParams,
                                    navController
                                )
                            }
                        }

                        composable(
                            "create-network-jwt/{authJwtType}/{userAuth}/{authJwt}/{userName}?networkName={networkName}",
                            arguments = listOf(
                                // a new X account's suggested network name; absent for the others
                                navArgument("networkName") {
                                    nullable = true
                                    defaultValue = null
                                },
                            ),
                        ) { backStackEntry ->

                            val userAuth = backStackEntry.arguments?.getString("userAuth") ?: ""
                            val authJwt = backStackEntry.arguments?.getString("authJwt") ?: ""
                            val userName = backStackEntry.arguments?.getString("userName") ?: ""
                            // "google" from the native button, "apple" (or "google") from the ur.io sso bridge
                            val authJwtType = backStackEntry.arguments?.getString("authJwtType")?.ifEmpty { null } ?: "google"
                            val networkName = backStackEntry.arguments?.getString("networkName") ?: ""

                            val createNetworkParams = LoginCreateNetworkParams.LoginCreateAuthJwtParams(
                                userAuth = userAuth,
                                authJwtType = authJwtType,
                                authJwt = authJwt,
                                userName = userName,
                                referralCode = referralCode,
                                networkName = networkName,
                            )

                            LoginCreateNetwork(
                                createNetworkParams,
                                navController
                            )
                        }

                        composable(
                            "verify/{userAuth}?sendErrorCode={sendErrorCode}" +
                                "&sendErrorMessage={sendErrorMessage}" +
                                "&sendErrorRetryAfterSeconds={sendErrorRetryAfterSeconds}",
                            arguments = listOf(
                                navArgument("sendErrorCode") {
                                    nullable = true
                                    defaultValue = null
                                },
                                navArgument("sendErrorMessage") {
                                    nullable = true
                                    defaultValue = null
                                },
                                navArgument("sendErrorRetryAfterSeconds") {
                                    nullable = true
                                    defaultValue = null
                                },
                            ),
                        ) { backStackEntry ->

                            val arguments = backStackEntry.arguments
                            val userAuth = arguments?.getString("userAuth") ?: ""
                            // set by verifyRoute when the login or sign-up did not send a code
                            val sendError = arguments?.getString("sendErrorCode")?.let { code ->
                                VerifySendError(
                                    code = code,
                                    message = arguments.getString("sendErrorMessage") ?: "",
                                    retryAfterSeconds = arguments.getString("sendErrorRetryAfterSeconds")
                                        ?.toLongOrNull() ?: 0L,
                                )
                            }

                            LoginVerify(
                                userAuth,
                                navController,
                                sendError = sendError,
                            )
                        }

                        composable("reset-password/{userAuth}") { backStackEntry ->

                            val userAuth = backStackEntry.arguments?.getString("userAuth") ?: ""

                            LoginPasswordReset(
                                userAuth,
                                navController
                            )
                        }

                        composable("reset-password-after-send/{userAuth}") { backStackEntry ->

                            val userAuth = backStackEntry.arguments?.getString("userAuth") ?: ""

                            LoginPasswordResetAfterSend(
                                userAuth,
                                navController
                            )
                        }

                        composable("create-network-instant") {
                            val context = LocalContext.current
                            val application = context.applicationContext as? com.bringyour.network.MainApplication
                            val loginActivity = context as? com.bringyour.network.LoginActivity
                            val createNetworkInstantViewModel: CreateNetworkInstantViewModel = hiltViewModel()
                            val seedphrase by createNetworkInstantViewModel.seedphrase.collectAsState()

                            // the referral link's (or Play install referrer's) code
                            // applies to an instant account too, as on the
                            // create-network routes above
                            LaunchedEffect(referralCode) {
                                createNetworkInstantViewModel.seedReferralCode(referralCode)
                            }

                            val scope = rememberCoroutineScope()
                            var contentVisible by remember { mutableStateOf(true) }
                            var welcomeVisible by remember { mutableStateOf(false) }
                            var finishInProgress by remember { mutableStateOf(false) }

                            // the account exists server side and its jwt is persisted
                            // before the phrase is shown, so there is no way back out of
                            // this screen -- both exits go forward into the app, and a
                            // failed finish leaves the phrase up to retry instead of
                            // stranding an account whose seedphrase was never seen.
                            // Entering plays the welcome animation every other sign-in
                            // plays before the main activity opens on its Enter card
                            val continueIntoApp: () -> Unit = continueIntoApp@{
                                if (!finishInProgress) {
                                    val app = application
                                    val activity = loginActivity
                                    if (app == null || activity == null) {
                                        return@continueIntoApp
                                    }
                                    val request = createNetworkInstantViewModel.loginRequest ?: return@continueIntoApp
                                    if (!app.isCurrentLoginRequest(request)) return@continueIntoApp
                                    finishInProgress = true
                                    val completed: (LoginRequest, LoginClientCompletion) -> Unit = { asked, completion ->
                                        if (completion is LoginClientCompletion.Ready) {
                                            activity.finishAuthenticatedLoginAfterWelcome(asked)
                                        }
                                        scope.launch {
                                            if (!app.ownsLoginRequest(asked)) return@launch
                                            if (completion is LoginClientCompletion.Failed) {
                                                finishInProgress = false
                                                android.util.Log.e(
                                                    "LoginNavHost",
                                                    "auth client finish err: ${completion.message}",
                                                )
                                                // the session limit says what to do
                                                android.widget.Toast.makeText(
                                                    context,
                                                    signInClientFailureMessage(context, completion)
                                                        ?: context.getString(R.string.error_logging_in_please_try_again),
                                                    android.widget.Toast.LENGTH_LONG,
                                                ).show()
                                                welcomeVisible = false
                                                contentVisible = true
                                                return@launch
                                            }
                                            contentVisible = false
                                            delay(500)
                                            if (app.isCurrentLoginRequest(asked)) welcomeVisible = true
                                        }
                                    }
                                    // the new account is linked to a Team's provider that waits for one, and the
                                    // Team's sign-in takes its place where that lets the person in at once
                                    app.teamSignIn.linkFirst(request.networkSpace, request.byJwt.orEmpty()) { teamByJwt ->
                                        val teamRequest = teamByJwt?.let { app.beginLoginRequest() }
                                        if (teamByJwt != null && teamRequest != null) {
                                            app.authenticateNetworkSession(teamRequest, teamByJwt, newNetwork = false) { completed(teamRequest, it) }
                                        } else {
                                            app.authenticateLoginClient(request) { completed(request, it) }
                                        }
                                    }
                                }
                            }

                            val createdSeedphrase = seedphrase
                            if (createdSeedphrase == null) {
                                CreateNetworkInstant(
                                    beginLoginRequest = { application?.beginLoginRequest() },
                                    appLogin = { request, jwt, newNetwork, completion ->
                                        application?.persistNetworkSession(
                                            request,
                                            jwt,
                                            newNetwork,
                                            completion,
                                        ) ?: completion(false)
                                    },
                                    onBack = {
                                        navController.popBackStack()
                                    },
                                    createNetworkInstantViewModel = createNetworkInstantViewModel
                                )
                            } else {
                                AnimatedVisibility(
                                    visible = contentVisible,
                                    exit = fadeOut(),
                                ) {
                                    SeedphraseDisplayScreen(
                                        seedphrase = createdSeedphrase,
                                        onConfirmed = {
                                            // saved: the account's phrase is confirmed (owner decision 10)
                                            application?.pendingAccounts?.newestPhraseConfirmed()
                                            continueIntoApp()
                                        },
                                        onBack = continueIntoApp
                                    )
                                }
                                if (welcomeVisible) {
                                    WelcomeAnimatedOverlayLogin()
                                }
                            }
                        }
                    }

                    // a "?guest" deep link: guest accounts are gone, so offer the
                    // instant (seedphrase-backed) account instead of silently creating
                    // one whose generated seedphrase the user never sees
                    LaunchedEffect(startInstantCreate) {
                        if (startInstantCreate) {
                            // singleTop: this effect re-runs after an activity
                            // recreate, when the nav controller has already restored
                            // this destination
                            navController.navigate("create-network-instant") {
                                launchSingleTop = true
                            }
                        }
                    }

                    // an unlinked wallet auth was received by the activity (eg the bittensor
                    // sign message deep link) -> route into the create network flow
                    // an sso identity (apple / google through the ur.io bridge) for a user
                    // with no network yet -> route into the create network flow
                    LaunchedEffect(jwtCreateNetworkParams) {
                        jwtCreateNetworkParams?.let { params ->
                            val encodedType = Uri.encode(params.authJwtType)
                            val encodedUserAuth = Uri.encode(params.userAuth.ifEmpty { "-" })
                            val encodedAuthJwt = Uri.encode(params.authJwt)
                            val encodedUserName = Uri.encode(params.userName.ifEmpty { "-" })
                            // a new X account's network name field starts with the api's suggestion
                            val networkNameQuery = if (params.networkName.isNotEmpty()) {
                                "?networkName=${Uri.encode(params.networkName)}"
                            } else {
                                ""
                            }
                            navController.navigate("create-network-jwt/${encodedType}/${encodedUserAuth}/${encodedAuthJwt}/${encodedUserName}${networkNameQuery}")
                        }
                    }

                    LaunchedEffect(walletCreateNetworkParams) {
                        walletCreateNetworkParams?.let { params ->

                            val encodedBlockchain = Uri.encode(params.blockchain)
                            val encodedPublicKey = Uri.encode(params.publicKey)
                            val encodedSignedMessage = Uri.encode(params.signedMessage)
                            val encodedSignature = Uri.encode(params.signature)

                            navController.navigate("create-network/${encodedBlockchain}/${encodedPublicKey}/${encodedSignedMessage}/${encodedSignature}")
                        }
                    }

                    FullScreenOverlay(
                        referralCode = null,
                        overlayViewModel = overlayViewModel
                    )
                }

            }

            if (welcomeOverlayVisible) {
                WelcomeAnimatedOverlayLogin()
            }

            signInNotice?.let { notice ->
                SignInNoticeAlert(
                    notice = notice,
                    onDismiss = { signInNotice = null },
                    leftTeam = leftTeam,
                )
            }

            SignInClientLimitOffer()

            // a network-level failure reaching URnetwork offers the connection
            // region picker; it never changes the region by itself
            CantReachRegionPrompt()

            // over the sign-in screens, which stay as they are
            if (phraseApplication != null && leftSeedphrase != null) {
                SeedphraseDisplayScreen(
                    seedphrase = leftSeedphrase.seedphrase,
                    onConfirmed = { phraseApplication.seedphraseActions.leftSaved(leftSeedphrase) },
                    onBack = { phraseApplication.seedphraseActions.leftSaved(leftSeedphrase) }
                )
            }

        }
    }

}
