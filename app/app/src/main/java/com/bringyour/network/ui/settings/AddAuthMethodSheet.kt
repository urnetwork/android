package com.bringyour.network.ui.settings

import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.shared.models.ApiErrorClassifier
import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.components.rememberFoldSafeSheetState
import android.util.Log
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URCodeInput
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.login.SSO_OAUTH_PURPOSE_ADD
import com.bringyour.network.ui.login.BrowserSignInOutcome
import com.bringyour.network.ui.login.BrowserSignInProvider
import com.bringyour.network.ui.login.SsoProvider
import com.bringyour.network.ui.login.SsoSignInButton
import com.bringyour.network.ui.login.SsoSignInMethod
import com.bringyour.network.ui.login.ResendCode
import com.bringyour.network.ui.login.SolanaChallengeSignResult
import com.bringyour.network.ui.login.VerifySendError
import com.bringyour.network.ui.login.VerifySendNotice
import com.bringyour.network.ui.login.browserSignInStore
import com.bringyour.network.ui.login.finishBrowserSignIn
import com.bringyour.network.ui.login.launchAppleOAuth
import com.bringyour.network.ui.login.launchBittensorBridge
import com.bringyour.network.ui.login.launchBrowserSignIn
import com.bringyour.network.ui.login.rememberSsoDefaultStack
import com.bringyour.network.ui.login.requestAndSignSolanaChallenge
import com.bringyour.network.ui.login.signInRefusalLine
import com.bringyour.network.ui.login.signedInErrorMessage
import com.bringyour.network.ui.login.solanaWalletFailureText
import com.bringyour.network.ui.login.ssoJwtPayload
import com.bringyour.network.ui.login.ssoOAuthAttempts
import com.bringyour.network.ui.login.toVerifySendError
import com.bringyour.network.ui.login.verifyFailureMessage
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.wallet.BittensorProofFlow
import com.bringyour.network.ui.wallet.BittensorProofSheets
import com.bringyour.network.ui.wallet.BittensorWallets
import com.bringyour.network.ui.wallet.bittensorSignatureMismatchText
import com.bringyour.network.ui.wallet.bittensorSignatureMismatchWallet
import com.bringyour.network.ui.wallet.bittensorWalletDisplayName
import com.bringyour.sdk.AddAuthArgs
import com.bringyour.sdk.AuthVerifyArgs
import com.bringyour.sdk.AuthVerifySendArgs
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.WalletAuthArgs
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val verifyCodeLength = 6

// the method picker's buttons per row: with Microsoft and X, the labels no
// longer fit one row's width on a phone
private const val ADD_AUTH_METHODS_PER_ROW = 3

/**
 * Adds a sign-in method to the current network (Settings, and a legacy guest's
 * in-place conversion through GuestConversionSheet). The options are the same
 * as every app's ([addAuthMethods]): the sign-in screen's single sign-on stack
 * (Google, Apple, Microsoft and X, as the sdk's stack holds them), a
 * Solana or Bittensor wallet, and an email or phone. A single sign-on option
 * is the stack's button of one look (SsoSignInButton). Single sign-on and
 * wallet sign-ins are added once AddAuth succeeds. An email or phone is added
 * unverified, so the sheet then sends a code and asks for it (AddSignInFlow);
 * `onAdded` runs only after authVerify accepts the code. With [codeUserAuth], an
 * email or phone added before whose code was never entered, the sheet opens on
 * the code and sends a new one.
 */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddAuthMethodSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    // the build offers single sign-on, as on the flavor's login screen (every
    // flavor now; github adds Google through the browser)
    showSsoOptions: Boolean,
    activityResultSender: ActivityResultSender?,
    isAddingAuth: Boolean,
    addAuth: (AddAuthArgs, onSuccess: () -> Unit, onError: (AddAuthRefusal) -> Unit) -> Unit,
    onAdded: () -> Unit,
    codeUserAuth: String = "",
) {
    if (!visible) {
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberFoldSafeSheetState()
    val verifyErrMsg = stringResource(id = R.string.verify_error)
    // a wrong or expired code, the verify step's line
    val verifyCodeErrMsg = stringResource(id = R.string.verify_input_invalid)

    // bumped on every flow change so the sheet recomposes
    var flowVersion by remember { mutableIntStateOf(0) }
    var resendRequested by remember { mutableStateOf(false) }
    val flow = remember {
        AddSignInFlow(
            object : AddSignInSession<AddAuthArgs> {
                override fun addAuth(args: AddAuthArgs, onSuccess: () -> Unit, onError: (AddAuthRefusal) -> Unit) {
                    addAuth(args, onSuccess, onError)
                }

                override fun sendCode(
                    userAuth: String,
                    done: (transportError: Boolean, sendError: VerifySendError?) -> Unit,
                ) {
                    sendCodeWithOutcome(userAuth) { transportError, sendError, _ -> done(transportError, sendError) }
                }

                override fun sendCodeWithOutcome(
                    userAuth: String,
                    done: (transportError: Boolean, sendError: VerifySendError?, outcomeUnknown: Boolean) -> Unit,
                ) {
                    val api = (context.applicationContext as? MainApplication)?.api
                    if (api == null) {
                        done(true, null, false)
                        return
                    }
                    val args = AuthVerifySendArgs()
                    args.userAuth = userAuth
                    args.useNumeric = true
                    // a rate limit or failed send comes back in `result.error`, with the retry time
                    args.resultErrors = true
                    api.authVerifySend(args) { result, err ->
                        // a send whose outcome is unknown may have sent the code (the sdk's kind)
                        val outcomeUnknown = ApiErrorClassifier.sdk.classify(err)?.outcomeUnknown == true
                        val transportError = err != null || result == null
                        val sendError = result?.error?.toVerifySendError()
                        scope.launch {
                            if (resendRequested && !transportError && sendError == null) {
                                Toast.makeText(context, context.getString(R.string.verification_code_sent_2), Toast.LENGTH_SHORT).show()
                            }
                            resendRequested = false
                            done(transportError, sendError, outcomeUnknown)
                        }
                    }
                }

                override fun verifyCode(userAuth: String, code: String, done: (error: String?) -> Unit) {
                    val api = (context.applicationContext as? MainApplication)?.api
                    if (api == null) {
                        done(verifyErrMsg)
                        return
                    }
                    val args = AuthVerifyArgs()
                    args.userAuth = userAuth
                    args.verifyCode = code
                    // the jwt in the result is not installed: the session stays on this network.
                    // The server still mints one, so the network's cap of active sessions
                    // can refuse it (sessions_limit_reached: this device is signed in)
                    api.authVerify(args) { result, err ->
                        val verified = err == null && result != null && result.error == null
                        val refusalCode = result?.error?.code ?: ""
                        // the sdk's kind of the failed verify, read from the call's
                        // error as the sdk handed it over
                        val refusalKind = Sdk.verifyRefusalKindForError(
                            err,
                            result != null,
                            refusalCode,
                            result?.error?.message ?: "",
                        )
                        scope.launch {
                            done(
                                if (verified) {
                                    null
                                } else {
                                    // the session cap's line of a signed-in device, else the
                                    // sign-in verify step's line: a refused code, or why the
                                    // code was not checked. Never the server's English
                                    signedInErrorMessage(context, refusalCode, null)
                                        ?: verifyFailureMessage(context, refusalKind, verifyErrMsg, verifyCodeErrMsg)
                                }
                            )
                        }
                    }
                }
            },
            nowMillis = System::currentTimeMillis,
        ).apply {
            onChanged = { flowVersion += 1 }
        }
    }
    var code by remember { mutableStateOf(List(verifyCodeLength) { "" }) }
    // read so every flow change recomposes
    @Suppress("UNUSED_VARIABLE") val observedFlowVersion = flowVersion
    val verifying = flow.step == AddSignInStep.ENTER_CODE || flow.step == AddSignInStep.VERIFYING

    // the sign-in screen's providers, in the stack's order, without an api
    // call: one the server switched off is refused with the server's words
    val ssoStack = rememberSsoDefaultStack(showSsoOptions)
    val methods = remember(ssoStack) { addAuthMethods(ssoStack) }
    var chosenMethod by remember { mutableStateOf<AddAuthMethod?>(null) }
    // the first method until one is chosen, and again when the stack leaves
    // out the one chosen
    val selectedMethod = chosenMethod?.takeIf { it in methods } ?: methods.first()
    // a single sign-on option's button spins while an add runs
    val ssoInFlight = isAddingAuth || flow.busy

    var email by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    var password by remember { mutableStateOf(TextFieldValue("")) }
    var addError by remember { mutableStateOf<String?>(null) }

    var walletConnectJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var isConnectingWallet by remember { mutableStateOf(false) }

    // `manualWalletId`: the Bittensor wallet the signature was pasted from (null: a
    // wallet signed it); a signature from another account than the entered address
    // names it, any other refusal reads as sent
    val addWallet: (WalletAuthArgs, String?) -> Unit = { walletAuth, manualWalletId ->
        val args = AddAuthArgs()
        args.walletAuth = walletAuth
        flow.add(
            AddedSignInMethod.WALLET,
            args,
            "",
            {
                Toast.makeText(context, context.getString(R.string.wallet_sign_in_method_added), Toast.LENGTH_SHORT).show()
                onAdded()
            },
            { refusal ->
                addError = bittensorSignatureMismatchWallet(refusal.code, manualWalletId)
                    ?.let { bittensorSignatureMismatchText(context, it) }
                    ?: refusal.message
            }
        )
    }

    val bittensorAdd = remember {
        BittensorAddSignInController(
            flow = BittensorProofFlow(nowMillis = System::currentTimeMillis),
            scope = scope,
            api = { (context.applicationContext as? MainApplication)?.api },
            setError = { addError = it },
            defaultError = { context.getString(R.string.error_connecting_to_wallet) },
            addWalletAuth = { auth ->
                val walletAuth = WalletAuthArgs()
                walletAuth.blockchain = auth.blockchain
                walletAuth.publicKey = auth.publicKey
                walletAuth.message = auth.message
                walletAuth.signature = auth.signature
                addWallet(walletAuth, auth.manualWalletId)
            },
            openUrl = { url -> launchBittensorBridge(context, url) },
            refusalError = { failed ->
                BittensorWallets.refusalText(
                    failed.code,
                    failed.detail,
                    failed.bridgeCode,
                    bittensorWalletDisplayName(failed.walletId),
                ) { res, walletName ->
                    if (walletName == null) context.getString(res) else context.getString(res, walletName)
                }
            },
        )
    }

    // back from the WalletConnect page: a bridge that already returned is done
    LifecycleResumeEffect(bittensorAdd) {
        bittensorAdd.onResumed()
        onPauseOrDispose {}
    }

    // a WalletConnect bridge return for this sheet, handed over by the LoginActivity
    val bittensorReturn by BittensorAddSignInReturns.pending.collectAsState()
    LaunchedEffect(bittensorReturn) {
        BittensorAddSignInReturns.take()?.let { bittensorAdd.handleReturn(it) }
    }

    DisposableEffect(Unit) {
        onDispose {
            walletConnectJob?.cancel()
            bittensorAdd.flow.dismiss()
        }
    }

    // the browser flows (Apple everywhere, Google on github) return through the
    // LoginActivity (ur://oauth/<provider>), which hands an add attempt's
    // return here; a login never takes it. Adding never changes the session jwt.
    // A single sign-on refusal shows the server's words, else the generic line
    // (SignInRefusal.kt)
    val ssoReturn by SsoAddSignInReturns.pending.collectAsState()
    LaunchedEffect(ssoReturn) {
        val r = SsoAddSignInReturns.take() ?: return@LaunchedEffect
        val outcome = ssoAddOutcome(r.provider, ssoOAuthAttempts(context, r.provider), r.ssoReturn) { idToken ->
            ssoJwtPayload(idToken)?.optString("nonce")
        }
        when (outcome) {
            is SsoAddOutcome.Add -> {
                val args = AddAuthArgs()
                args.authJwt = outcome.auth.authJwt
                args.authJwtType = outcome.auth.authJwtType
                val (method, addedMessage) = when (r.provider) {
                    SsoProvider.APPLE -> AddedSignInMethod.APPLE to R.string.apple_sign_in_method_added
                    SsoProvider.GOOGLE -> AddedSignInMethod.GOOGLE to R.string.google_sign_in_method_added
                }
                flow.add(
                    method,
                    args,
                    "",
                    {
                        Toast.makeText(context, context.getString(addedMessage), Toast.LENGTH_SHORT).show()
                        onAdded()
                    },
                    { refusal -> addError = signInRefusalLine(refusal.message, context.getString(R.string.login_error)) }
                )
            }
            is SsoAddOutcome.Failed -> {
                addError = signInRefusalLine(outcome.error, context.getString(R.string.login_error))
            }
            SsoAddOutcome.Stray -> {
                // not this sheet's attempt (a stray or replayed return): the
                // attempt in flight keeps waiting for its own, and nothing is shown
                Log.i("AddAuthMethodSheet", "${r.provider.authJwtType} add: not this attempt's return; ignored")
            }
        }
    }

    // Microsoft's and X's browser flows return through the LoginActivity too
    // (ur://oauth/microsoft, ur://oauth/x), which hands an add attempt's return
    // url here; the sdk finishes the provider's pending add attempt with it, and
    // a login never takes it
    val browserReturn by BrowserAddSignInReturns.pending.collectAsState()
    LaunchedEffect(browserReturn) {
        val r = BrowserAddSignInReturns.take() ?: return@LaunchedEffect
        when (val outcome = finishBrowserSignIn(r.provider, browserSignInStore(context, r.provider), r.returnUrl, SSO_OAUTH_PURPOSE_ADD)) {
            is BrowserSignInOutcome.SignIn -> {
                val args = AddAuthArgs()
                args.authJwt = outcome.idToken
                args.authJwtType = r.provider.authJwtType
                val method = when (r.provider) {
                    BrowserSignInProvider.MICROSOFT -> AddedSignInMethod.MICROSOFT
                    BrowserSignInProvider.X -> AddedSignInMethod.X
                }
                flow.add(
                    method,
                    args,
                    "",
                    {
                        Toast.makeText(context, context.getString(r.provider.addedRes), Toast.LENGTH_SHORT).show()
                        onAdded()
                    },
                    { refusal -> addError = signInRefusalLine(refusal.message, context.getString(R.string.login_error)) }
                )
            }
            is BrowserSignInOutcome.Failed -> {
                addError = outcome.message ?: context.getString(outcome.messageRes)
            }
            BrowserSignInOutcome.Ignored -> {}
        }
    }

    LaunchedEffect(codeUserAuth) {
        if (codeUserAuth.isNotEmpty()) {
            flow.resumeCode(codeUserAuth) {
                Toast.makeText(context, context.getString(R.string.sign_in_method_added_successfully), Toast.LENGTH_SHORT).show()
                onAdded()
            }
        }
    }

    // a full code verifies; a rejected one is cleared so it can be retyped
    LaunchedEffect(code) {
        val codeStr = code.joinToString("")
        if (codeStr.length == verifyCodeLength && !flow.busy) {
            flow.submitCode(codeStr)
        }
    }
    LaunchedEffect(flow.verifyError) {
        if (flow.verifyError != null) {
            code = List(verifyCodeLength) { "" }
        }
    }
    // re-enables Resend and counts a rate limit down
    LaunchedEffect(flowVersion) {
        while (flow.resendWaitMillis() != null) {
            delay(1000L)
            flowVersion += 1
        }
    }

    val formValid = when (selectedMethod) {
        AddAuthMethod.EMAIL -> email.text.isNotBlank() && Sdk.passwordLongEnough(password.text)
        else -> true
    }

    val onAddClick: () -> Unit = {
        addError = null
        when (selectedMethod) {
            AddAuthMethod.EMAIL -> {
                val args = AddAuthArgs()
                args.userAuth = email.text
                args.password = password.text
                code = List(verifyCodeLength) { "" }
                flow.add(
                    AddedSignInMethod.PASSWORD,
                    args,
                    email.text,
                    {
                        Toast.makeText(context, context.getString(R.string.sign_in_method_added_successfully), Toast.LENGTH_SHORT).show()
                        onAdded()
                    },
                    { refusal -> addError = refusal.message }
                )
            }
            else -> { /* Google/Wallet complete on their own callback, no explicit Add click */ }
        }
    }

    // Microsoft and X: the sdk's browser flow in a Custom Tab, started as an add
    // attempt; its return arrives through BrowserAddSignInReturns above
    val launchBrowserAdd: (BrowserSignInProvider) -> Unit = { provider ->
        addError = null
        val apiUrl = (context.applicationContext as? MainApplication)
            ?.networkSpaceManagerProvider?.getNetworkSpace()?.apiUrl
        if (!launchBrowserSignIn(context, provider, apiUrl, SSO_OAUTH_PURPOSE_ADD)) {
            addError = context.getString(provider.errorRes)
        }
    }

    FoldSafeModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(KitSpace.l)
        ) {
            if (verifying) {
                AddedSignInVerifyStep(
                    flow = flow,
                    code = code,
                    onCodeChange = { newCode ->
                        code = newCode
                        flow.clearVerifyError()
                    },
                    onResend = {
                        resendRequested = true
                        if (!flow.resend()) {
                            resendRequested = false
                        }
                    },
                )
            } else {
                Text(
                    stringResource(id = R.string.add_a_sign_in_method),
                    style = MaterialTheme.typography.headlineSmall
                )

                Spacer(modifier = Modifier.height(KitSpace.xs))

                Text(
                    stringResource(id = R.string.link_another_way_to_sign_in_to),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted
                )

                Spacer(modifier = Modifier.height(KitSpace.l))

                methods.chunked(ADD_AUTH_METHODS_PER_ROW).forEachIndexed { rowIndex, rowMethods ->
                    if (rowIndex > 0) Spacer(modifier = Modifier.height(KitSpace.s))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(KitSpace.s)
                    ) {
                        rowMethods.forEach { method ->
                            // URButton has no `modifier` parameter (checked against its
                            // real signature in URButton.kt) — wrap it in a weighted Box
                            // instead of trying to pass modifier through to URButton itself.
                            androidx.compose.foundation.layout.Box(modifier = Modifier.weight(1f)) {
                                URButton(
                                    style = if (method == selectedMethod) ButtonStyle.PRIMARY else ButtonStyle.SECONDARY,
                                    onClick = {
                                        chosenMethod = method
                                        addError = null
                                    }
                                ) { buttonTextStyle ->
                                    Text(
                                        when (method) {
                                            AddAuthMethod.GOOGLE -> stringResource(id = R.string.google)
                                            AddAuthMethod.APPLE -> stringResource(id = R.string.apple)
                                            AddAuthMethod.MICROSOFT -> stringResource(id = R.string.microsoft)
                                            AddAuthMethod.X -> stringResource(id = R.string.x)
                                            AddAuthMethod.WALLET -> stringResource(id = R.string.wallet)
                                            AddAuthMethod.EMAIL -> stringResource(id = R.string.site_app_email)
                                        },
                                        style = buttonTextStyle
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(KitSpace.l))

                when (selectedMethod) {
                    AddAuthMethod.GOOGLE -> {
                        // Google Sign-In is per-flavor code (com.google.android.gms.*
                        // is not on github's classpath) -- every flavor's source set
                        // provides its own GoogleAddAuthButton with this exact
                        // signature (Play services on google/solana_dapp,
                        // the browser flow on ungoogle/github, whose return
                        // arrives through SsoAddSignInReturns above).
                        GoogleAddAuthButton(
                            addAuth = { args, onSuccess, onError ->
                                flow.add(AddedSignInMethod.GOOGLE, args, "", onSuccess) { refusal ->
                                    onError(signInRefusalLine(refusal.message, context.getString(R.string.login_error)))
                                }
                            },
                            isAddingAuth = ssoInFlight,
                            onAdded = onAdded,
                            onError = { msg -> addError = msg }
                        )
                    }
                    AddAuthMethod.APPLE -> {
                        // Apple has no Android SDK: the login's web flow in a Custom Tab,
                        // started as an add attempt (AppleOAuthSession purpose add)
                        SsoAddSignInOption(
                            provider = SsoSignInMethod.APPLE,
                            hintRes = R.string.sign_in_with_your_apple_id_to,
                            inFlight = ssoInFlight,
                            onClick = {
                                addError = null
                                val apiUrl = (context.applicationContext as? MainApplication)
                                    ?.networkSpaceManagerProvider?.getNetworkSpace()?.apiUrl
                                if (!launchAppleOAuth(context, apiUrl, SSO_OAUTH_PURPOSE_ADD)) {
                                    addError = context.getString(R.string.login_error)
                                }
                            },
                        )
                    }
                    AddAuthMethod.MICROSOFT -> {
                        SsoAddSignInOption(
                            provider = SsoSignInMethod.MICROSOFT,
                            hintRes = R.string.sign_in_with_microsoft_to_add_it,
                            inFlight = ssoInFlight,
                            onClick = { launchBrowserAdd(BrowserSignInProvider.MICROSOFT) },
                        )
                    }
                    AddAuthMethod.X -> {
                        SsoAddSignInOption(
                            provider = SsoSignInMethod.X,
                            hintRes = R.string.sign_in_with_x_to_add_it,
                            inFlight = ssoInFlight,
                            onClick = { launchBrowserAdd(BrowserSignInProvider.X) },
                        )
                    }
                    AddAuthMethod.WALLET -> {
                        Text(
                            stringResource(id = R.string.connect_solana_wallet_to_add_sign_in_method),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted
                        )
                        Spacer(modifier = Modifier.height(KitSpace.xs))
                        Text(
                            stringResource(id = R.string.connect_bittensor_wallet_to_add_sign_in_method),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted
                        )
                        Spacer(modifier = Modifier.height(KitSpace.m))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(KitSpace.s)
                        ) {
                            addAuthWalletChains.forEach { chain ->
                                androidx.compose.foundation.layout.Box(modifier = Modifier.weight(1f)) {
                                    when (chain) {
                                        AddAuthWalletChain.SOLANA -> URButton(
                                            onClick = {
                                                walletConnectJob = scope.launch {
                                                    activityResultSender?.let { sender ->
                                                        val api = (context.applicationContext as? MainApplication)?.api
                                                        if (api == null) {
                                                            addError = context.getString(R.string.error_connecting_to_wallet)
                                                            return@launch
                                                        }
                                                        isConnectingWallet = true
                                                        // an add challenge, asked with this signed-in network's
                                                        // credential: the server issues one only to the network
                                                        // that asks, and /auth/add-auth takes no other
                                                        when (val result = requestAndSignSolanaChallenge(sender, api, Sdk.BittensorWalletPurposeAdd)) {
                                                            is SolanaChallengeSignResult.Success -> {
                                                                val walletAuth = WalletAuthArgs()
                                                                walletAuth.publicKey = result.signed.publicKey
                                                                walletAuth.signature = result.signed.signature
                                                                walletAuth.message = result.signed.message
                                                                walletAuth.blockchain = "solana"
                                                                addWallet(walletAuth, null)
                                                            }
                                                            // the sdk's message for why the wallet did not
                                                            // sign, every app's (no wallet app included)
                                                            is SolanaChallengeSignResult.WalletFailed -> {
                                                                addError = solanaWalletFailureText(context, result.failure)
                                                            }
                                                            // the server's challenge failed, not the wallet
                                                            is SolanaChallengeSignResult.ChallengeUnavailable -> {
                                                                addError = context.getString(R.string.login_error)
                                                            }
                                                        }
                                                        isConnectingWallet = false
                                                    }
                                                }
                                            },
                                            style = ButtonStyle.SECONDARY,
                                            enabled = !isAddingAuth && !isConnectingWallet && !flow.busy,
                                            isProcessing = isConnectingWallet
                                        ) { buttonTextStyle ->
                                            Text(stringResource(id = R.string.solana_wallet), style = buttonTextStyle)
                                        }
                                        AddAuthWalletChain.BITTENSOR -> URButton(
                                            onClick = { bittensorAdd.start() },
                                            style = ButtonStyle.SECONDARY,
                                            enabled = !isAddingAuth && !isConnectingWallet && !flow.busy,
                                        ) { buttonTextStyle ->
                                            Text(stringResource(id = R.string.bittensor_wallet), style = buttonTextStyle)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    AddAuthMethod.EMAIL -> {
                        URTextInput(
                            value = email,
                            onValueChange = { email = it },
                            label = stringResource(id = R.string.site_app_email),
                            placeholder = stringResource(id = R.string.your_email_com),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Email)
                        )
                        Spacer(modifier = Modifier.height(KitSpace.m))
                        URTextInput(
                            value = password,
                            onValueChange = { password = it },
                            label = stringResource(id = R.string.password_label),
                            placeholder = stringResource(id = R.string.enter_a_password),
                            isPassword = true
                        )
                        Spacer(modifier = Modifier.height(KitSpace.s))
                        Text(
                            stringResource(id = R.string.password_support_txt),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                }

                if (addError != null) {
                    Spacer(modifier = Modifier.height(KitSpace.m))
                    URInlineErrorText(addError)
                }

                if (selectedMethod == AddAuthMethod.EMAIL) {
                    Spacer(modifier = Modifier.height(KitSpace.l))
                    URButton(
                        onClick = onAddClick,
                        enabled = !isAddingAuth && formValid,
                        isProcessing = isAddingAuth
                    ) { buttonTextStyle ->
                        Text(stringResource(id = R.string.add_sign_in_method_2), style = buttonTextStyle)
                    }
                }
            }

            Spacer(modifier = Modifier.height(KitSpace.l))
        }
    }

    // the wallet chooser and manual proof, the login's "Sign in with Bittensor" sheets
    BittensorProofSheets(
        flow = bittensorAdd.flow,
        onChoose = bittensorAdd::choose,
        onSubmit = bittensorAdd::submit,
    )
}

/**
 * A single sign-on option of the sheet: its line, then its button in the
 * sign-in screen's look (SsoSignInButton), which spins while an add runs. The
 * sheet's Apple, Microsoft and X options and every flavor's Google option
 * (GoogleAddAuthButton) are this.
 */
@Composable
fun SsoAddSignInOption(
    provider: SsoSignInMethod,
    @StringRes hintRes: Int,
    inFlight: Boolean,
    onClick: () -> Unit,
) {
    Text(
        stringResource(id = hintRes),
        style = MaterialTheme.typography.bodyMedium,
        color = TextMuted
    )
    Spacer(modifier = Modifier.height(KitSpace.m))
    SsoSignInButton(
        provider = provider,
        onClick = onClick,
        enabled = !inFlight,
        processing = inFlight,
    )
}

/**
 * The code step after an email or phone was added: the code input, the verify
 * error, and Resend with the send notice (LoginVerify's).
 */
@Composable
private fun AddedSignInVerifyStep(
    flow: AddSignInFlow<*>,
    code: List<String>,
    onCodeChange: (List<String>) -> Unit,
    onResend: () -> Unit,
) {
    val isEmail = Sdk.classifyUserAuth(flow.userAuth).kind == Sdk.UserAuthKindEmail
    val noticeText = when (val notice = flow.noticeNow()) {
        null, VerifySendNotice.Sent -> null
        VerifySendNotice.SendFailed -> stringResource(id = R.string.error_sending_verification_code)
        VerifySendNotice.Unconfirmed -> stringResource(id = R.string.verify_send_outcome_unknown)
        is VerifySendNotice.RateLimited -> pluralStringResource(
            id = R.plurals.verify_code_rate_limited,
            count = notice.minutes,
            notice.minutes,
        )
        is VerifySendNotice.ServerMessage -> notice.message
    }

    // both lines say a code was sent
    if (flow.codeSent) {
        Text(
            stringResource(id = if (isEmail) R.string.login_verify_header else R.string.login_verify_check_phone),
            style = MaterialTheme.typography.headlineSmall
        )
        Spacer(modifier = Modifier.height(KitSpace.xs))
        Text(
            stringResource(id = R.string.login_verify_details),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted
        )
        Spacer(modifier = Modifier.height(KitSpace.l))
    }

    URCodeInput(
        value = code,
        onValueChange = onCodeChange,
        codeLength = verifyCodeLength,
        enabled = !flow.busy,
    )

    Spacer(modifier = Modifier.height(KitSpace.s))
    URInlineErrorText(flow.verifyError)

    Spacer(modifier = Modifier.height(KitSpace.l))

    ResendCode(
        resendCode = onResend,
        resendBtnEnabled = flow.canResend(),
        resendInProgress = flow.sending,
        resendError = noticeText
    )
}
