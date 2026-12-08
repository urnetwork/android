package com.bringyour.network.ui.login

import com.bringyour.network.ui.connection_region.CantReachPrompt
import com.bringyour.network.ui.components.tabletForm
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.compose.rememberNavController
import com.bringyour.sdk.NetworkCreateArgs
import com.bringyour.sdk.Sdk
import com.bringyour.network.LoginActivity
import com.bringyour.network.LoginClientCompletion
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.SignupAcquisition
import com.bringyour.network.ui.components.TermsCheckbox
import com.bringyour.network.ui.components.ProductUpdatesOptOutRow
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.components.referral.ReferralAppliedChip
import com.bringyour.network.ui.components.referral.ReferralCodeInput
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.unit.TextUnit
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.DisabledIcon
import com.bringyour.network.ui.theme.labelOnButtonBlue
import com.bringyour.network.ui.wallet.bittensorSignatureMismatchText
import com.bringyour.network.ui.wallet.bittensorSignatureMismatchWallet
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.bringyour.network.ui.components.overlays.WelcomeAnimatedOverlayLogin

// Base class with common parameters
open class CommonLoginParams(
    var referralCode: String?
)

// Sealed class with specific parameters, properly initializing the base class
sealed class LoginCreateNetworkParams(
    referralCode: String?
) : CommonLoginParams(
    referralCode
) {
     class LoginCreateUserAuthParams(
        val userAuth: String,
        referralCode: String?
    ) : LoginCreateNetworkParams(
        // userAuth,
        referralCode
    )

     class LoginCreateAuthJwtParams(
        val authJwt: String,
        val authJwtType: String,
        val userName: String,
        val userAuth: String,
        referralCode: String?,
        // the name the network name field starts with: the api's suggestion
        // for a new X account (AuthLoginResult.network_name), else ""
        val networkName: String = "",
    ) : LoginCreateNetworkParams(
         // userAuth,
         referralCode
    )

    class LoginCreateWalletParams(
        val blockchain: String,
        val publicKey: String,
        val signedMessage: String,
        val signature: String,
        referralCode: String?,
        // the Bittensor wallet the signature was pasted from (null: a wallet signed
        // it), named when the server refuses a signature from another account
        val manualWalletId: String? = null,
    ) : LoginCreateNetworkParams(
        referralCode
    )
}

/**
 * The name the network name field starts with for these params: the api's
 * suggestion carried by a single sign-on sign-up (an X account's), else null.
 */
fun createNetworkNamePrefill(params: LoginCreateNetworkParams): String? =
    (params as? LoginCreateNetworkParams.LoginCreateAuthJwtParams)?.networkName?.trim()?.ifEmpty { null }

@Composable
fun LoginCreateNetwork(
    params: LoginCreateNetworkParams,
    navController: NavController,
    loginCreateNetworkViewModel: LoginCreateNetworkViewModel = hiltViewModel()
) {

    val referralInput = loginCreateNetworkViewModel.referralInput

    LaunchedEffect(params.referralCode) {

        params.referralCode?.let { code ->
            if (code.isNotEmpty()) {
                referralInput.setCode(TextFieldValue(code))
                referralInput.check {}
            }
        }
    }

    // a new X account's field starts with the name the api suggests from the X
    // handle, once; the field stays editable
    LaunchedEffect(params) {
        createNetworkNamePrefill(params)?.let { networkName ->
            loginCreateNetworkViewModel.prefillNetworkName(networkName)
        }
    }

    LoginCreateNetwork(
        params,
        navController,
        validateNetworkName = loginCreateNetworkViewModel.validateNetworkName,
        isValidatingNetworkName = loginCreateNetworkViewModel.isValidatingNetworkName,
        emailOrPhone = loginCreateNetworkViewModel.emailOrPhone,
        setEmailOrPhone = loginCreateNetworkViewModel.setEmailOrPhone,
        networkName = loginCreateNetworkViewModel.networkName,
        setNetworkName = loginCreateNetworkViewModel.setNetworkName,
        networkNameErrorExists = loginCreateNetworkViewModel.networkNameErrorExists,
        networkNameCheckFailed = loginCreateNetworkViewModel.networkNameCheckFailed,
        password = loginCreateNetworkViewModel.password,
        setPassword = loginCreateNetworkViewModel.setPassword,
        termsAgreed = loginCreateNetworkViewModel.termsAgreed,
        setTermsAgreed = loginCreateNetworkViewModel.setTermsAgreed,
        productUpdates = loginCreateNetworkViewModel.productUpdates,
        setProductUpdates = loginCreateNetworkViewModel.setProductUpdates,
        createNetworkArgs = loginCreateNetworkViewModel.createNetworkArgs,
        networkNameIsValid = loginCreateNetworkViewModel.networkNameIsValid,
        networkNameSupportingText = loginCreateNetworkViewModel.networkNameSupportingText,
        setNetworkNameSupportingText = loginCreateNetworkViewModel.setNetworkNameSupportingText,
        referralCode = referralInput.code,
        setReferralCode = referralInput.setCode,
        checkReferralCode = { referralInput.check {} },
        isValidReferralCode = referralInput.isValid,
        isValidatingReferralCode = referralInput.isValidating,
        isReferralCodeRejected = referralInput.isRejected,
        referralCodeInputSupportingTextRes = referralInput.supportingTextRes,
   )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginCreateNetwork(
    params: LoginCreateNetworkParams,
    navController: NavController,
    networkName: TextFieldValue,
    setNetworkName: (TextFieldValue) -> Unit,
    validateNetworkName: (String) -> Unit,
    isValidatingNetworkName: Boolean,
    emailOrPhone: TextFieldValue,
    setEmailOrPhone: (TextFieldValue) -> Unit,
    password: TextFieldValue,
    setPassword: (TextFieldValue) -> Unit,
    networkNameErrorExists: Boolean,
    networkNameCheckFailed: Boolean = false,
    termsAgreed: Boolean,
    setTermsAgreed: (Boolean) -> Unit,
    productUpdates: Boolean = true,
    setProductUpdates: (Boolean) -> Unit = {},
    networkNameIsValid: Boolean,
    createNetworkArgs: (LoginCreateNetworkParams) -> NetworkCreateArgs,
    setNetworkNameSupportingText: (String) -> Unit,
    networkNameSupportingText: String,
    referralCode: TextFieldValue,
    setReferralCode: (TextFieldValue) -> Unit,
    checkReferralCode: () -> Unit,
    isValidReferralCode: Boolean,
    isValidatingReferralCode: Boolean,
    isReferralCodeRejected: Boolean,
    referralCodeInputSupportingTextRes: Int?
) {
    val context = LocalContext.current
    val application = context.applicationContext as? MainApplication
    val loginActivity = context as? LoginActivity

    LaunchedEffect(params) {
        when(params) {
            is LoginCreateNetworkParams.LoginCreateUserAuthParams -> {
                setEmailOrPhone(TextFieldValue(params.userAuth))
            }
            else -> Unit
        }
    }

    var inProgress by remember { mutableStateOf(false) }
    var createNetworkError by remember { mutableStateOf<String?>(null) }
    var welcomeOverlayVisible by remember { mutableStateOf(false) }
    var isContentVisible by remember { mutableStateOf(true) }

    // This is intentionally a plain `val`, recomputed on every recomposition,
    // and not wrapped in `remember { derivedStateOf { ... } }`.
    //
    // `remember` with no keys only evaluates its calculation once, on this
    // composable's first composition, and caches the result forever after.
    // The lambda passed to `derivedStateOf` closes over this function's plain
    // parameters (termsAgreed, networkName, networkNameIsValid, etc.) - not
    // Compose State objects - so that closure freezes at their FIRST-composition
    // values (all false/empty) and never observes later updates. That made the
    // "Continue" button appear permanently disabled/gray no matter what the user
    // typed or checked, until something forced a full teardown-and-rebuild of the
    // composition (e.g. rotating the device, which recreates the Activity because
    // this screen has no `android:configChanges` entry for orientation) - a fresh
    // first composition then captured the already-correct state and rendered
    // correctly. See LoginVerify.kt's resendBtnEnabled for a *correct* use of this
    // pattern: it only closes over `remember { mutableStateOf(...) }` locals
    // (stable State references), not passed-in parameters, so it isn't stale.
    //
    // This calculation is cheap, so there's no benefit to memoizing it anyway -
    // recomputing a few boolean checks on every recomposition is free, and doing
    // so guarantees it always reflects the current parameter values.
    val isBtnEnabled = when(params) {
        is LoginCreateNetworkParams.LoginCreateUserAuthParams -> {
            !inProgress &&
                    // an email address or a phone number the login sends
                    // (Sdk.classifyUserAuth, one rule on every app)
                    Sdk.classifyUserAuth(emailOrPhone.text).valid &&
                    (networkName.text.length >= 6) &&
                    (password.text.length >= 12) &&
                    !isValidatingNetworkName &&
                    !networkNameErrorExists &&
                    networkNameIsValid &&
                    termsAgreed
        }
        is LoginCreateNetworkParams.LoginCreateAuthJwtParams -> {
            !inProgress &&
                    Sdk.classifyUserAuth(params.userAuth).kind == Sdk.UserAuthKindEmail &&
                    (networkName.text.length >= 6) &&
                    (params.authJwt.isNotEmpty()) &&
                    (params.authJwtType.isNotEmpty()) &&
                    !isValidatingNetworkName &&
                    !networkNameErrorExists &&
                    networkNameIsValid &&
                    termsAgreed
        }
        is LoginCreateNetworkParams.LoginCreateWalletParams -> {
            !inProgress &&
                (networkName.text.length >= 6) &&
                (params.publicKey.isNotEmpty()) &&
                (params.signature.isNotEmpty()) &&
                (params.signedMessage.isNotEmpty()) &&
                (params.blockchain.isNotEmpty()) &&
                !isValidatingNetworkName &&
                !networkNameErrorExists &&
                networkNameIsValid &&
                termsAgreed
        }
    }

    val createNetworkErrorMsg = stringResource(id = R.string.create_network_error)

    val scope = rememberCoroutineScope()

    val createNetwork: () -> Unit = createNetwork@{
        if (!isBtnEnabled || inProgress) {
            return@createNetwork
        }

        val args = createNetworkArgs(params)
        // where this install came from, if Play told us (SignupAcquisition),
        // on every sign-in method this screen creates with
        SignupAcquisition.pending(context)?.let { acquisition ->
            args.acquisition = acquisition
        }
        createNetworkError = null
        inProgress = true

        val request = application?.beginLoginRequest() ?: run {
            inProgress = false
            return@createNetwork
        }
        request.api.networkCreate(args) { result, err ->
            application.dispatchLoginResult(request) {
                if (err != null) {
                    CantReachPrompt.shared.report(err)
                    scope.launch {
                        if (!application.ownsLoginRequest(request)) return@launch
                        createNetworkError = signInFailureMessage(context, err, null, null, createNetworkErrorMsg)
                        inProgress = false
                    }
                } else if (result == null) {
                    scope.launch {
                        if (!application.ownsLoginRequest(request)) return@launch
                        createNetworkError = createNetworkErrorMsg
                        inProgress = false
                    }
                } else if (result.error != null) {
                    // a pasted signature from another account than the entered
                    // address names the wallet; any other refusal shows the
                    // server's words, else the screen's generic line (SignInRefusal.kt)
                    val mismatchWallet = bittensorSignatureMismatchWallet(
                        result.error.code,
                        (params as? LoginCreateNetworkParams.LoginCreateWalletParams)?.manualWalletId,
                    )
                    scope.launch {
                        if (!application.ownsLoginRequest(request)) return@launch
                        createNetworkError = mismatchWallet?.let { bittensorSignatureMismatchText(context, it) }
                            ?: signInRefusalMessage(context, result.error.code, result.error.message, createNetworkErrorMsg)
                        inProgress = false
                    }
                } else if (result.network != null && result.network.byJwt.isNotEmpty()) {
                    application.authenticateNetworkSession(
                        request,
                        result.network.byJwt,
                        newNetwork = true,
                    ) { completion ->
                        if (completion is LoginClientCompletion.Ready) {
                            loginActivity?.finishAuthenticatedLoginAfterWelcome(request)
                        }
                        scope.launch {
                            if (!application.ownsLoginRequest(request)) return@launch
                            val error = (completion as? LoginClientCompletion.Failed)?.message
                            if (completion is LoginClientCompletion.Ready) {
                                createNetworkError = null
                                isContentVisible = false
                                delay(500)
                                if (application.isCurrentLoginRequest(request)) welcomeOverlayVisible = true
                                return@launch
                            }
                            inProgress = false
                            createNetworkError = error ?: createNetworkErrorMsg

                            val visibility = loginRetryVisibility()
                            isContentVisible = visibility.contentVisible
                            welcomeOverlayVisible = visibility.welcomeOverlayVisible
                        }
                    }
                } else if (result.verificationRequired != null) {
                    scope.launch {
                        if (!application.ownsLoginRequest(request)) return@launch
                        val verificationUserAuth = when (params) {
                            is LoginCreateNetworkParams.LoginCreateUserAuthParams -> params.userAuth
                            is LoginCreateNetworkParams.LoginCreateAuthJwtParams ->
                                result.verificationRequired.userAuth
                            is LoginCreateNetworkParams.LoginCreateWalletParams -> null
                        }

                        verificationUserAuth?.let {
                            navController.navigate(
                                verifyRoute(
                                    it,
                                    result.verificationRequired.sendError?.toVerifySendError(),
                                )
                            )
                        } ?: run {
                            createNetworkError = createNetworkErrorMsg
                        }

                        inProgress = false
                    }
                } else {
                    scope.launch {
                        if (!application.ownsLoginRequest(request)) return@launch
                        createNetworkError = createNetworkErrorMsg
                        inProgress = false
                    }
                }
            }
        } ?: run {
            createNetworkError = createNetworkErrorMsg
            inProgress = false
        }

    }

    val networkNameUnavailable = stringResource(id = R.string.network_name_unavailable)
    val networkNameCheckFailedText = stringResource(id = R.string.network_name_check_failed)
    val invalidNetworkNameLength = stringResource(id = R.string.network_name_length_error)
    val networkNameAvailable = stringResource(id = R.string.available)

    val titleSize: TextUnit = dimensionResource(id = R.dimen.login_title_size).value.sp

    LaunchedEffect(networkNameErrorExists, networkNameCheckFailed, networkNameIsValid, networkName.text) {
        if (networkName.text.isEmpty()) {
            setNetworkNameSupportingText("")
        } else if (networkName.text.length < 6) {
            setNetworkNameSupportingText(invalidNetworkNameLength)
        } else if (networkNameErrorExists) {
            setNetworkNameSupportingText(networkNameUnavailable)
        } else if (networkNameCheckFailed) {
            setNetworkNameSupportingText(networkNameCheckFailedText)
        } else if (networkNameIsValid) {
            setNetworkNameSupportingText(networkNameAvailable)
        } else {
            setNetworkNameSupportingText("")
        }
    }

    AnimatedVisibility(
        visible = isContentVisible,
        enter = EnterTransition.None,
        exit = fadeOut()
    ) {

        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = {},
                    navigationIcon = {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = stringResource(id = R.string.back)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = PageBackground
                    ),
                    actions = {},
                )
            }
        ) { innerPadding ->

            // mobile or tablet
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {

                Row {
                    Text(
                        stringResource(id = R.string.join_urnetwork),
                        style = MaterialTheme.typography.headlineLarge,
                        textAlign = TextAlign.Center,
                        fontSize = titleSize
                    )
                }

                Spacer(modifier = Modifier.height(dimensionResource(id = R.dimen.login_margin_lg)))

                NetworkCreateForm(
                    params = params,
                    emailOrPhone = emailOrPhone,
                    networkName = networkName,
                    setNetworkName = setNetworkName,
                    validateNetworkName = validateNetworkName,
                    isValidatingNetworkName = isValidatingNetworkName,
                    networkNameErrorExists = networkNameErrorExists,
                    password = password,
                    setPassword = setPassword,
                    termsAgreed = termsAgreed,
                    setTermsAgreed = setTermsAgreed,
                    productUpdates = productUpdates,
                    setProductUpdates = setProductUpdates,
                    isBtnEnabled = isBtnEnabled,
                    onCreateNetwork = {
                        createNetwork()
                    },
                    networkNameSupportingText = networkNameSupportingText,
                    referralCode = referralCode,
                    setReferralCode = setReferralCode,
                    checkReferralCode = checkReferralCode,
                    isValidReferralCode = isValidReferralCode,
                    isValidatingReferralCode = isValidatingReferralCode,
                    isReferralCodeRejected = isReferralCodeRejected,
                    referralCodeInputSupportingTextRes = referralCodeInputSupportingTextRes,
                    isInProgress = inProgress,
                    createNetworkError = createNetworkError,
                    clearCreateNetworkError = {
                        createNetworkError = null
                    }
                )
            }
        }
    }


    if (welcomeOverlayVisible) {
        WelcomeAnimatedOverlayLogin()
    }

}

@Composable
private fun NetworkCreateForm(
    params: LoginCreateNetworkParams,
    emailOrPhone: TextFieldValue,
    networkName: TextFieldValue,
    setNetworkName: (TextFieldValue) -> Unit,
    validateNetworkName: (String) -> Unit,
    isValidatingNetworkName: Boolean,
    networkNameErrorExists: Boolean,
    networkNameSupportingText: String,
    password: TextFieldValue,
    setPassword: (TextFieldValue) -> Unit,
    termsAgreed: Boolean,
    setTermsAgreed: (Boolean) -> Unit,
    productUpdates: Boolean = true,
    setProductUpdates: (Boolean) -> Unit = {},
    isBtnEnabled: Boolean,
    isInProgress: Boolean,
    onCreateNetwork: () -> Unit,
    referralCode: TextFieldValue,
    setReferralCode: (TextFieldValue) -> Unit,
    checkReferralCode: () -> Unit,
    isValidReferralCode: Boolean,
    isValidatingReferralCode: Boolean,
    isReferralCodeRejected: Boolean,
    referralCodeInputSupportingTextRes: Int?,
    createNetworkError: String?,
    clearCreateNetworkError: () -> Unit,
) {
    var debounceJob by remember { mutableStateOf<Job?>(null) }
    val coroutineScope = rememberCoroutineScope()

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        Column(
            modifier = Modifier
                .imePadding()
                .tabletForm()
        ) {

            if (params is LoginCreateNetworkParams.LoginCreateUserAuthParams) {
                URTextInput(
                    label = stringResource(id = R.string.user_auth_label),
                    value = emailOrPhone,
                    onValueChange = {},
                    enabled = false,
                    placeholder = stringResource(id = R.string.user_auth_placeholder),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next
                    ),
                )
            }

            URTextInput(
                label = stringResource(id = R.string.network_name_label),
                value = networkName,
                onValueChange = { newValue ->
                    val originalCursorPosition = newValue.selection.start

                    val filteredText = networkNameInputFilter(newValue.text)
                    val cursorOffset = newValue.text.length - filteredText.length
                    val newCursorPosition =
                        (originalCursorPosition - cursorOffset).coerceIn(0, filteredText.length)

                    val newNetworkName = newValue.copy(
                        text = filteredText,
                        selection = TextRange(newCursorPosition)
                    )

                    setNetworkName(newNetworkName)
                    clearCreateNetworkError()

                    debounceJob?.cancel()
                    debounceJob = coroutineScope.launch {
                        delay(500L)
                        validateNetworkName(newNetworkName.text)
                    }
                },
                placeholder = stringResource(id = R.string.network_name_placeholder),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Next
                ),
                isValidating = isValidatingNetworkName,
                isValid = !networkNameErrorExists,
                supportingText = networkNameSupportingText,
                enabled = !isInProgress,
                modifier = Modifier.testTag("acceptance.create.network")
            )

            if (params is LoginCreateNetworkParams.LoginCreateUserAuthParams) {

                URTextInput(
                    label = stringResource(id = R.string.password_label),
                    value = password,
                    onValueChange = { newValue ->
                        setPassword(newValue)
                        clearCreateNetworkError()
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    isPassword = true,
                    supportingText = stringResource(id = R.string.password_support_txt),
                    enabled = !isInProgress,
                    modifier = Modifier.testTag("acceptance.create.password")
                )
            }


            Spacer(modifier = Modifier.height(16.dp))

            Row {

                TermsCheckbox(
                    checked = termsAgreed,
                    onCheckChanged = { checked ->
                        setTermsAgreed(checked)
                        clearCreateNetworkError()
                    },
                    enabled = !isInProgress,
                    checkboxModifier = Modifier.testTag("acceptance.create.terms")
                )

            }

            Spacer(modifier = Modifier.height(12.dp))

            ProductUpdatesOptOutRow(
                checked = productUpdates,
                onCheckedChanged = setProductUpdates,
                enabled = !isInProgress,
            )

            // the switch's 48 dp touch target fills the rest
            Spacer(modifier = Modifier.height(10.dp))

            ReferralCodeInput(
                referralCode = referralCode,
                setReferralCode = { newValue ->
                    setReferralCode(newValue)
                    clearCreateNetworkError()
                },
                isValidating = isValidatingReferralCode,
                isRejected = isReferralCodeRejected,
                supportingTextRes = referralCodeInputSupportingTextRes,
                onDone = checkReferralCode,
                enabled = !isInProgress,
                modifier = Modifier.testTag("acceptance.create.referral")
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start
            ) {

                if (isValidReferralCode) {
                    ReferralAppliedChip()
                } else {
                    Text("")
                }

            }

            Spacer(modifier = Modifier.height(dimensionResource(id = R.dimen.login_margin_lg)))

            URButton(
                onClick = {
                    onCreateNetwork()
                },
                enabled = isBtnEnabled && !isInProgress,
                isProcessing = isInProgress,
                modifier = Modifier.testTag("acceptance.create.submit")
            ) { buttonTextStyle ->
                Text(stringResource(id = R.string.continue_txt), style = buttonTextStyle)
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (isBtnEnabled) labelOnButtonBlue(buttonTextStyle) else DisabledIcon
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            URInlineErrorText(
                createNetworkError,
                if (signupFormErrorIsTerminal(!createNetworkError.isNullOrEmpty(), isInProgress)) {
                    Modifier.testTag(ACCEPTANCE_CREATE_NETWORK_ERROR_TAG)
                } else {
                    Modifier
                },
            )
        }
    }
}

@Preview
@Composable
private fun LoginNetworkCreatePreview() {

    val params = LoginCreateNetworkParams.LoginCreateUserAuthParams(
        userAuth = "hello@urnetwork.com",
        referralCode = "1234567890"
    )

    val navController = rememberNavController()

    val mockCreateNetworkArgs: (LoginCreateNetworkParams) -> NetworkCreateArgs = {
        NetworkCreateArgs()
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
                LoginCreateNetwork(
                    params,
                    navController,
                    validateNetworkName = {},
                    isValidatingNetworkName = false,
                    emailOrPhone = TextFieldValue("hello@ur.io"),
                    setEmailOrPhone = {},
                    networkName = TextFieldValue("hello-world"),
                    setNetworkName = {},
                    networkNameErrorExists = false,
                    password = TextFieldValue("abcdefghijk"),
                    setPassword = {},
                    termsAgreed = false,
                    setTermsAgreed = {},
                    createNetworkArgs = mockCreateNetworkArgs,
                    networkNameIsValid = true,
                    networkNameSupportingText = "",
                    setNetworkNameSupportingText = {},
                    referralCode = TextFieldValue(""),
                    setReferralCode = {},
                    checkReferralCode = {},
                    isValidReferralCode = true,
                    isValidatingReferralCode = false,
                    isReferralCodeRejected = false,
                    referralCodeInputSupportingTextRes = null
                )
            }
        }
    }
}
