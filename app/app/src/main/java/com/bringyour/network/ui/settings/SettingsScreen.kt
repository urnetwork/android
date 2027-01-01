package com.bringyour.network.ui.settings


import com.bringyour.network.ui.components.StillWorkingText
import com.bringyour.network.ui.components.URSnackbarHost
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog
import com.bringyour.network.ui.components.URTextButton
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.BuildConfig
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.util.Base64
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Outbound
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.compose.rememberNavController
import com.bringyour.network.LoginActivity
import com.bringyour.network.MainApplication
import com.bringyour.network.ui.account.AccountViewModel
import com.bringyour.network.ui.components.InfoIconWithOverlay
import com.bringyour.network.ui.components.SupportContact
import com.bringyour.network.ui.components.openSupportUri
import com.bringyour.network.ui.components.URSwitch
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.ui.components.URTextInputLabel
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.components.URDialog
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSpinner
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.theme.BlueLight
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.R
import com.bringyour.network.ShownPlan
import com.bringyour.network.ui.components.ShownPlanName
import com.bringyour.network.ui.components.LoginMode
import com.bringyour.network.ui.components.PlanAccountNameLine
import com.bringyour.network.ui.components.proBenefits
import com.bringyour.sdk.Sdk
import com.bringyour.network.TAG
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.navigateToUpgrade
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.shared.models.ProvideControlMode
import com.bringyour.network.ui.shared.models.ProvidePowerMode
import com.bringyour.network.ui.shared.viewmodels.OverlayViewModel
import com.bringyour.network.ui.shared.viewmodels.Plan
import com.bringyour.network.ui.shared.viewmodels.PlanViewModel
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.MediumOverlay
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.upgrade.SubscriptionManageLine
import com.bringyour.network.ui.upgrade.SubscriptionStateText
import com.bringyour.network.ui.wallet.BittensorKeyScreenRequests
import com.bringyour.network.ui.wallet.BittensorKeySignOut
import com.bringyour.network.ui.wallet.EarningsViewModel
import com.bringyour.network.ui.wallet.SeekerSignOutcome
import com.bringyour.network.ui.wallet.SeekerVerifyNotice
import com.bringyour.network.ui.wallet.requestSeekerVerifyChallenge
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import com.solana.mobilewalletadapter.clientlib.ConnectionIdentity
import com.solana.mobilewalletadapter.clientlib.MobileWalletAdapter
import com.solana.mobilewalletadapter.clientlib.Solana
import com.solana.mobilewalletadapter.clientlib.TransactionResult
import com.solana.mobilewalletadapter.clientlib.successPayload
import com.solana.publickey.SolanaPublicKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.TimeZone
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.findViewTreeLifecycleOwner
import com.bringyour.network.TAG
import com.bringyour.network.ui.components.ProvideCellPicker
import com.bringyour.network.ui.components.ProvideControlModePicker
import com.bringyour.network.ui.components.ProvidePowerModePicker
import com.bringyour.network.ui.components.ProvideShareLimitsPicker
import com.bringyour.sdk.ProvideShareLimits
import com.bringyour.sdk.ProvideShareStatus
import com.bringyour.network.location.MockLocationStatus
import com.bringyour.network.location.MockLocationTarget
import com.bringyour.network.ui.connect.providerlocations.MockLocationViewModel
import com.bringyour.network.ui.login.SeedphraseDisplayScreen
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel

/**
 * Stateful root composable for the Settings screen, observing view model states
 * and binding UI callbacks for account management, network modes, permissions,
 * seed phrase verification, and mock location synchronization.
 *
 * @param navController Navigation controller for routing to nested screens and external flows.
 * @param accountViewModel ViewModel managing authenticated user profile and client identity.
 * @param planViewModel ViewModel managing subscription tier and upgrade options.
 * @param settingsViewModel ViewModel managing application configuration and hardware preferences.
 * @param overlayViewModel ViewModel managing global overlay dialogs and sheets.
 * @param activityResultSender Sender for Mobile Wallet Adapter (MWA) activity results.
 * @param earningsViewModel ViewModel managing earnings, rewards, and Seeker token holder status.
 * @param isPro True if the current account holds an active supporter subscription tier.
 * @param currentStore The store of the current subscription, null when there is none.
 * @param planNotices The lines under the plan row (the payment failed notice, PaymentPastDueNotice,
 *   and the free trial's status, TrialStatusLine).
 * @param trialReminderEnabled The "Trial reminder" switch (TrialReminders), on by default.
 * @param setTrialReminderEnabled Turns the trial reminder on or off.
 * @param productUpdatesOpenedByPrompt The one-time product-updates prompt opened this visit
 *   (SETTINGS_OPENED_BY_PRODUCT_UPDATES_PROMPT): the screen lands on that row once, and a tick
 *   turned on during the visit records the prompt as where.
 * @param mockLocationViewModel ViewModel managing mock location simulation preferences and status.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    navController: NavController,
    accountViewModel: AccountViewModel,
    planViewModel: PlanViewModel,
    settingsViewModel: SettingsViewModel,
    overlayViewModel: OverlayViewModel,
    activityResultSender: ActivityResultSender?,
    earningsViewModel: EarningsViewModel,
    isPro: Boolean,
    currentStore: String? = null,
    planNotices: @Composable () -> Unit = {},
    // the sdk's plan (support inbox 4074): Loading or Unreachable until the
    // server answers, never Free; retryPlan reads the balance again
    shownPlan: ShownPlan = if (isPro) ShownPlan.Pro else ShownPlan.Free,
    retryPlan: () -> Unit = {},
    // follows a restored purchase until the plan shows it (RestorePurchasesRow)
    pollSubscriptionBalance: () -> Unit = {},
    trialReminderEnabled: Boolean = true,
    setTrialReminderEnabled: (Boolean) -> Unit = {},
    // opens Rate URnetwork, the feedback survey, in the five-tab shell
    // (Q-UI-16); null leaves the row out, as today's Support tab holds it
    openRateUrnetwork: (() -> Unit)? = null,
    // the sidecar's pages, in the five-tab shell alone; null leaves them out
    sidecarSettings: SidecarSettingsLinks? = null,
    // the way to what a removed device left to confirm, null for none
    settingsToConfirm: (@Composable () -> Unit)? = null,
    // leads to one of the person's Teams, in the five-tab shell alone
    openTeam: ((networkId: String) -> Unit)? = null,
    productUpdatesOpenedByPrompt: Boolean = false,
    mockLocationViewModel: MockLocationViewModel = hiltViewModel(),
    logExportViewModel: LogExportViewModel = hiltViewModel(),
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = LocalView.current.findViewTreeLifecycleOwner() as? ComponentActivity
    val mockLocationState by mockLocationViewModel.state.collectAsState()
    val hostedProxies = (LocalContext.current.applicationContext as? MainApplication)?.hostedProxies
    val cloudProxyEntry = hostedProxies?.collectAsState()?.value?.entry ?: Sdk.HostedProxiesEntryUnchanged

    LaunchedEffect(Unit) {
        mockLocationViewModel.refreshEligibility()
    }

    DisposableEffect(lifecycleOwner, activity, settingsViewModel, mockLocationViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                mockLocationViewModel.refreshEligibility()
                activity?.let(settingsViewModel::checkPermissionStatus)
                // as Settings shows, and as the app comes back while it does:
                // the product-updates address confirms outside the app, and
                // the earnings email stops from its unsubscribe link
                settingsViewModel.refreshProductUpdates()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationsAllowed = settingsViewModel.permissionGranted.collectAsState().value
    val showDeleteAccountDialog = settingsViewModel.showDeleteAccountDialog.collectAsState().value
    val isPresentingAuthCodeDialog = settingsViewModel.isPresentingAuthCodeDialog.collectAsState().value
    val authCode = settingsViewModel.authCode.collectAsState().value

    val networkUser = accountViewModel.networkUser.collectAsState().value
    // the account the plan is on, as the Account screen names it; none for a guest
    val planAccountNetworkName = networkUser?.networkName ?: ""
    val planAccountGuest = accountViewModel.loginMode == LoginMode.Guest
    val planAccountName = remember(planAccountNetworkName, planAccountGuest) {
        Sdk.planAccountName(planAccountNetworkName, planAccountGuest)
    }
    val authMethods = networkUser?.authMethods ?: emptyList()
    // Change email, while the account has an email sign-in (NetworkUser.EmailSignIn)
    val emailChangeAvailable = networkUser?.emailSignIn?.isNotEmpty() == true
    val isAddingAuth = settingsViewModel.isAddingAuth.collectAsState().value
    val isRemovingAuth = settingsViewModel.isRemovingAuth.collectAsState().value

    var presentAddAuthSheet by rememberSaveable { mutableStateOf(false) }
    var presentEmailChangeSheet by rememberSaveable { mutableStateOf(false) }
    var pendingRemoveMethod by remember { mutableStateOf<String?>(null) }
    var removeAuthError by remember { mutableStateOf<String?>(null) }

    val generatedSeedphrase = settingsViewModel.generatedSeedphrase.collectAsState().value
    val isGeneratingSeedphrase = settingsViewModel.isGeneratingSeedphrase.collectAsState().value
    val isRegeneratingSeedphrase = settingsViewModel.isRegeneratingSeedphrase.collectAsState().value

    var pendingSeedphraseAction by remember { mutableStateOf<SeedphraseAction?>(null) }
    val seedphraseLine = settingsViewModel.seedphraseLine.collectAsState().value
    // a phrase generate made but couldn't show: the dialog turns to Regenerate
    // and stays so, while its request runs and after it
    LaunchedEffect(seedphraseLine) {
        if (seedphraseLine == SeedphraseLine.GenerateMade && pendingSeedphraseAction == SeedphraseAction.GENERATE) {
            pendingSeedphraseAction = SeedphraseAction.REGENERATE
        }
    }
    // a first copy that may still run, or a busy server: the dialog's action waits a few seconds
    var seedphraseHoldTick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_VARIABLE") val observedSeedphraseHoldTick = seedphraseHoldTick
    val seedphraseHeld = settingsViewModel.seedphraseHoldWaitMillis() != null
    LaunchedEffect(seedphraseLine, seedphraseHoldTick) {
        settingsViewModel.seedphraseHoldWaitMillis()?.let { wait ->
            delay(wait)
            seedphraseHoldTick += 1
        }
    }
    // a phrase may exist now, or a sign-in method's change couldn't be
    // confirmed: the account's sign-in methods are read again
    LaunchedEffect(Unit) {
        settingsViewModel.setOnSeedphraseUserChanged { accountViewModel.refreshNetworkUser() }
        settingsViewModel.setOnSignInMethodsUnsure { accountViewModel.refreshNetworkUser() }
    }

    // Close the confirm dialog only once the request actually succeeds (mirrors
    // the remove-sign-in-method dialog, which closes on its onSuccess callback,
    // not eagerly on tap) -- otherwise an async error has nowhere to render,
    // since seedphraseActionError lives inside this dialog's own content.
    LaunchedEffect(generatedSeedphrase) {
        if (generatedSeedphrase != null) {
            pendingSeedphraseAction = null
        }
    }

    val scope = rememberCoroutineScope()


    val solanaUri = Uri.parse("https://ur.io")
    val iconUri = Uri.parse("favicon.ico")
    val identityName = "URnetwork"
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val clipboardManager = LocalClipboardManager.current


    var isPresentingRenameDevice by rememberSaveable { mutableStateOf(false) }
    var editingDeviceName by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }

    // the bundled release note in the reader's language, which the version
    // row opens; with none the row stays plain text
    val releaseNotes = settingsViewModel.releaseNotes.collectAsState().value
    val locales = LocalConfiguration.current.locales
    val releaseNote = remember(releaseNotes, locales) {
        releaseNotes?.noteFor((0 until locales.size()).map { locales[it] })
    }
    var isPresentingReleaseNotes by rememberSaveable { mutableStateOf(false) }

    // where a product-updates tick turned on in this visit was turned on, and
    // whether the visit the prompt opened has landed on the row yet
    val productUpdatesSurface =
        if (productUpdatesOpenedByPrompt) Sdk.ProductUpdatesSurfacePrompt else Sdk.ProductUpdatesSurfaceSettings
    var productUpdatesLanded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        settingsViewModel.fetchDeviceInfo()
    }

    val signAndVerifySeekerHolder: () -> Unit = {
        scope.launch {

            // `connect` dispatches an association intent to MWA-compatible wallet apps.
            activityResultSender?.let { activityResultSender ->

                val showNotice: (SeekerVerifyNotice) -> Unit = { notice ->
                    val noticeMessage = when (notice) {
                        SeekerVerifyNotice.NoWalletApp ->
                            context.getString(R.string.seeker_verify_no_wallet_app)
                        SeekerVerifyNotice.Failed ->
                            context.getString(R.string.seeker_verify_failed)
                        is SeekerVerifyNotice.NotHolder ->
                            context.getString(R.string.seeker_token_not_found, notice.walletSuffix)
                        is SeekerVerifyNotice.ServerMessage -> notice.message
                    }
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            message = noticeMessage,
                            withDismissAction = true,
                            duration = SnackbarDuration.Indefinite
                        )
                    }
                }

                // the wallet signs a challenge issued to this network for a
                // Seeker verify, which the server takes once
                val api = (context.applicationContext as? MainApplication)?.api
                val message = api?.let { requestSeekerVerifyChallenge(it) }
                if (message == null) {
                    showNotice(SeekerVerifyNotice.Failed)
                    return@let
                }

                // Instantiate the MWA client object
                val walletAdapter = MobileWalletAdapter(
                    connectionIdentity = ConnectionIdentity(
                        identityUri = solanaUri,
                        iconUri = iconUri,
                        identityName = identityName,
                    ),
                )
                walletAdapter.blockchain = Solana.Mainnet

                val result = walletAdapter.transact(activityResultSender) { authResult ->
                    signMessagesDetached(arrayOf(message.toByteArray()), arrayOf((authResult.accounts.first().publicKey)))
                }

                // a wallet app that cannot sign is shown, not only logged
                val signedMessageBytes = (result as? TransactionResult.Success)
                    ?.successPayload?.messages?.firstOrNull()?.signatures?.firstOrNull()
                val signOutcome = when (result) {
                    is TransactionResult.Success ->
                        if (signedMessageBytes == null) SeekerSignOutcome.NoSignature else SeekerSignOutcome.Signed
                    is TransactionResult.NoWalletFound -> SeekerSignOutcome.NoWalletApp
                    is TransactionResult.Failure -> {
                        Log.i(TAG, "Error during transaction signing: ${result.e}")
                        SeekerSignOutcome.Failed
                    }
                }

                val signNotice = SeekerVerifyNotice.fromSign(signOutcome)
                if (signNotice != null) {
                    showNotice(signNotice)
                } else if (result is TransactionResult.Success && signedMessageBytes != null) {
                    val signatureBase64 = Base64.encodeToString(signedMessageBytes, Base64.NO_WRAP)
                    val pk = SolanaPublicKey(result.authResult.accounts.first().publicKey)

                    earningsViewModel.verifySeekerHolder(
                        pk,
                        message,
                        signatureBase64,
                        showNotice
                    )
                }
            }

        }
    }

    // Export Logs hands its zip to the share sheet, and says when there is
    // none (LogExport.kt)
    LogExportEffects(
        logExportViewModel = logExportViewModel,
        snackbarHostState = snackbarHostState,
    )

    SettingsScreen(
        navController,
        clientId = accountViewModel.clientId,
        currentPlan = if (isPro) Plan.Supporter else Plan.Basic,
        shownPlan = shownPlan,
        retryPlan = retryPlan,
        notificationsAllowed = notificationsAllowed,
        requestAllowNotifications = settingsViewModel.triggerPermissionRequest,
        notificationsPermanentlyDenied = settingsViewModel.notificationsPermanentlyDenied,
        trialReminderEnabled = trialReminderEnabled,
        setTrialReminderEnabled = setTrialReminderEnabled,
        connectionReminders = settingsViewModel.connectionReminders.collectAsState().value,
        toggleConnectionReminders = settingsViewModel.toggleConnectionReminders,
        dataPlanAlerts = settingsViewModel.dataPlanAlertsEnabled.collectAsState().value,
        toggleDataPlanAlerts = settingsViewModel.toggleDataPlanAlerts,
        productUpdatesRow = {
            ProductUpdatesRow(
                state = settingsViewModel.productUpdates,
                errorCode = settingsViewModel.productUpdatesError,
                updating = settingsViewModel.isUpdatingProductUpdates,
                onCheckedChange = { checked, email ->
                    settingsViewModel.updateProductUpdates(checked, email, productUpdatesSurface)
                },
                onResend = { settingsViewModel.resendProductUpdatesConfirmation(productUpdatesSurface) },
                onEmailEdited = { settingsViewModel.clearProductUpdatesError() },
                landHere = productUpdatesOpenedByPrompt && !productUpdatesLanded,
                onLanded = { productUpdatesLanded = true },
            )
        },
        restorePurchasesRow = {
            RestorePurchasesRow(
                planViewModel = planViewModel,
                snackbarHostState = snackbarHostState,
                pollSubscriptionBalance = pollSubscriptionBalance,
            )
        },
        earningsEmailRow = {
            EarningsEmailRow(
                state = settingsViewModel.earningsEmail,
                errorCode = settingsViewModel.earningsEmailError,
                onCheckedChange = { checked -> settingsViewModel.updateEarningsEmail(checked) },
            )
        },
        provideControlMode = settingsViewModel.provideControlMode,
        setProvideControlMode = settingsViewModel.setProvideControlMode,
        deviceName = settingsViewModel.deviceName,
        deviceSpec = settingsViewModel.deviceSpec,
        onEditDeviceName = {
            editingDeviceName = TextFieldValue(settingsViewModel.deviceName)
            isPresentingRenameDevice = true
        },
        networkName = networkUser?.networkName,
        planAccountName = planAccountName,
        showDeleteAccountDialog = showDeleteAccountDialog,
        setShowDeleteAccountDialog = settingsViewModel.setShowDeleteAccountDialog,
        deleteAccount = settingsViewModel.deleteAccount,
        isDeletingAccount = settingsViewModel.isDeletingAccount.collectAsState().value,
        deleteAccountWarning = settingsViewModel.deleteAccountWarning.collectAsState().value,
        deleteAccountConnections = settingsViewModel.deleteAccountConnections.collectAsState().value,
        openSubscriptionCancelPage = settingsViewModel.openSubscriptionCancelPage,
        openTeam = openTeam,
        routeLocal = settingsViewModel.routeLocal.collectAsState().value,
        toggleRouteLocal = settingsViewModel.toggleRouteLocal,
        snackbarHostState = snackbarHostState,
        signAndVerifySeekerHolder = signAndVerifySeekerHolder,
        isSeekerHolder = earningsViewModel.isSeekerHolder.collectAsState().value,
        version = settingsViewModel.version,
        onOpenReleaseNotes = if (releaseNote != null) {
            { isPresentingReleaseNotes = true }
        } else {
            null
        },
        allowProvideCell = settingsViewModel.allowProvideOnCell.collectAsState().value,
        toggleProvideCell = settingsViewModel.toggleAllowProvideOnCell,
        providePowerMode = settingsViewModel.providePowerMode.collectAsState().value,
        setProvidePowerMode = settingsViewModel.setProvidePowerMode,
        provideShareLimits = settingsViewModel.provideShareLimits.collectAsState().value,
        provideShareStatus = settingsViewModel.provideShareStatus.collectAsState().value,
        setProvideShareLimits = settingsViewModel.setProvideShareLimits,
        authCodeCreate = settingsViewModel.authCodeCreate,
        authCode = authCode,
        isCreatingAuthCode = settingsViewModel.isCreatingAuthCode.collectAsState().value,
        setDisplayAuthCodeDialog = settingsViewModel.setIsPresentingAuthCodeDialog,
        provideIndicatorColor = settingsViewModel.provideIndicatorColor,
        provideIndicatorRingColor = settingsViewModel.provideIndicatorRingColor,
        openStripePortal = settingsViewModel.openStripePortal,
        currentStore = currentStore,
        planNotices = planNotices,
        authMethods = authMethods,
        onRemoveAuthMethod = { method -> pendingRemoveMethod = method },
        onAddAuthMethodClick = { presentAddAuthSheet = true },
        emailChangeAvailable = emailChangeAvailable,
        onChangeEmailClick = { presentEmailChangeSheet = true },
        hasSeedphrase = authMethods.contains("seedphrase"),
        showRecoveryPhraseOffered = settingsViewModel.showRecoveryPhraseOffered.collectAsState().value,
        isGeneratingSeedphrase = isGeneratingSeedphrase,
        isRegeneratingSeedphrase = isRegeneratingSeedphrase,
        onSeedphraseActionClick = { action -> pendingSeedphraseAction = action },
        mockLocationEnabled = mockLocationState.enabled,
        mockLocationSetupComplete = mockLocationState.setupComplete,
        mockLocationStatus = mockLocationState.status,
        mockLocationTarget = mockLocationState.target,
        onToggleMockLocation = {
            val enabled = !mockLocationState.enabled
            mockLocationViewModel.setEnabled(enabled)
            if (mockLocationState.status == MockLocationStatus.ORPHANED || (enabled && !mockLocationState.setupComplete)) {
                navController.navigate(Route.MockLocationGuide)
            }
        },
        onOpenMockLocationGuide = {
            navController.navigate(Route.MockLocationGuide)
        },
        showCloudProxyEntry = CloudProxy.entryVisible(accountViewModel.loginMode),
        cloudProxyEntry = cloudProxyEntry,
        onCloudProxyClick = click@{
            // an account that needs Pro for a hosted proxy: the app's own
            // upgrade screen, never the page, which sells Pro
            if (CloudProxy.entryOpensUpgrade(cloudProxyEntry)) {
                navController.navigateToUpgrade(Sdk.PaywallEntryPointFeatureGate, Sdk.PaywallFeatureProxyProtocol)
                return@click
            }
            // Open the existing ur.io cloud proxies page (P150). Opened without a
            // one-time auth code for now; see CloudProxy for the signed-in follow-up.
            val linkHostName = (context.applicationContext as? MainApplication)
                ?.deviceManager?.networkSpace?.linkHostName
            val proxiesUrl = CloudProxy.proxiesUrl(
                linkHostName,
                storeApp = CloudProxy.isStoreApp(BuildConfig.BRINGYOUR_BUNDLE_DISTRIBUTION),
            )
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, proxiesUrl.toUri()))
            }
        },
        exportingLogs = logExportViewModel.exporting,
        onExportLogs = {
            logExportViewModel.export(context.cacheDir, System.currentTimeMillis())
        },
        onViewLogs = {
            navController.navigate(Route.LogViewer)
        },
        openRateUrnetwork = openRateUrnetwork,
        sidecarSettings = sidecarSettings,
        settingsToConfirm = settingsToConfirm,
    )

    if (isPresentingRenameDevice) {
        val deviceNameUpdated = stringResource(id = R.string.device_name_updated)
        val deviceNameUpdateFailed = stringResource(id = R.string.error_updating_device_name)
        URDialog(
            visible = true,
            onDismiss = { isPresentingRenameDevice = false }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(id = R.string.device_name_label),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(KitSpace.m))
                URTextInput(
                    value = editingDeviceName,
                    onValueChange = { editingDeviceName = it },
                    label = null,
                    placeholder = stringResource(id = R.string.device_name_label),
                )
                Spacer(modifier = Modifier.height(KitSpace.l))
                URButton(
                    onClick = {
                        settingsViewModel.updateDeviceName(editingDeviceName.text) { success ->
                            isPresentingRenameDevice = false
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    message = if (success) deviceNameUpdated else deviceNameUpdateFailed,
                                    withDismissAction = true,
                                    duration = SnackbarDuration.Short
                                )
                            }
                        }
                    },
                    enabled = !settingsViewModel.isUpdatingDeviceName
                ) { buttonTextStyle ->
                    Text(stringResource(id = R.string.save), style = buttonTextStyle)
                }
            }
        }
    }

    if (isPresentingAuthCodeDialog) {
        AuthCodeCreateDialog(
            authCode = authCode,
            errorText = settingsViewModel.authCodeError.collectAsState().value?.let { stringResource(id = it) },
            onDismissRequest = {
                settingsViewModel.setIsPresentingAuthCodeDialog(false)
            },
            copyAuthCode = {
                clipboardManager.setText(AnnotatedString(authCode ?: ""))
                settingsViewModel.setIsPresentingAuthCodeDialog(false)
            }
        )
    }

    AddAuthMethodSheet(
        visible = presentAddAuthSheet,
        onDismiss = { presentAddAuthSheet = false },
        showSsoOptions = BuildConfig.BRINGYOUR_BUNDLE_SSO_GOOGLE,
        activityResultSender = activityResultSender,
        isAddingAuth = isAddingAuth,
        addAuth = settingsViewModel.addAuth,
        onAdded = {
            presentAddAuthSheet = false
            accountViewModel.refreshNetworkUser()
        }
    )

    if (presentEmailChangeSheet) {
        EmailChangeSheet(
            onDismiss = { presentEmailChangeSheet = false },
            // the new email shows once the network user is read again
            onChanged = { accountViewModel.refreshNetworkUser() },
        )
    }

    if (isPresentingReleaseNotes && releaseNotes != null && releaseNote != null) {
        ReleaseNotesSheet(
            notes = releaseNotes,
            note = releaseNote,
            version = displayVersion(settingsViewModel.version),
            onDismiss = { isPresentingReleaseNotes = false },
        )
    }

    URDialog(
        visible = pendingRemoveMethod != null,
        onDismiss = {
            pendingRemoveMethod = null
            removeAuthError = null
        }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(id = R.string.remove_this_sign_in_method),
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(KitSpace.s))
            Text(
                stringResource(
                    id = R.string.are_you_sure_you_want_to_remove,
                    pendingRemoveMethod?.let { methodDisplayName(it) } ?: "",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
            if (removeAuthError != null) {
                Spacer(modifier = Modifier.height(KitSpace.s))
                URInlineErrorText(removeAuthError)
            }
            Spacer(modifier = Modifier.height(KitSpace.l))
            URButton(
                onClick = {
                    val method = pendingRemoveMethod ?: return@URButton
                    removeAuthError = null
                    settingsViewModel.removeAuth(
                        method,
                        {
                            pendingRemoveMethod = null
                            accountViewModel.refreshNetworkUser()
                        },
                        { msg -> removeAuthError = msg }
                    )
                },
                enabled = !isRemovingAuth,
                isProcessing = isRemovingAuth
            ) { buttonTextStyle ->
                Text(stringResource(id = R.string.remove), style = buttonTextStyle)
            }
        }
    }

    URDialog(
        visible = pendingSeedphraseAction != null,
        onDismiss = {
            pendingSeedphraseAction = null
            settingsViewModel.clearSeedphraseLine()
        }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            val isShow = pendingSeedphraseAction == SeedphraseAction.SHOW
            val isRegenerate = pendingSeedphraseAction == SeedphraseAction.REGENERATE || isShow
            val seedphraseActionError = seedphraseLine?.let { seedphraseLineText(context, it) }
            Text(
                stringResource(
                    id = when {
                        isShow -> R.string.seedphrase_show
                        isRegenerate -> R.string.regenerate_seedphrase_title
                        else -> R.string.generate_a_recovery_seedphrase
                    }
                ),
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(KitSpace.s))
            Text(
                stringResource(
                    id = when {
                        // a new phrase will be made and shown once, and any saved before stops working
                        isShow -> R.string.seedphrase_show_warning
                        isRegenerate -> R.string.regenerate_seedphrase_body
                        else -> R.string.a_seedphrase_lets_you_recover_your_account_2
                    }
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
            if (seedphraseActionError != null) {
                Spacer(modifier = Modifier.height(KitSpace.s))
                URInlineErrorText(seedphraseActionError)
            }
            Spacer(modifier = Modifier.height(KitSpace.l))
            URButton(
                onClick = {
                    if (isRegenerate) {
                        settingsViewModel.regenerateSeedphrase()
                    } else {
                        settingsViewModel.generateSeedphrase()
                    }
                },
                enabled = !isGeneratingSeedphrase && !isRegeneratingSeedphrase && !seedphraseHeld,
                isProcessing = isGeneratingSeedphrase || isRegeneratingSeedphrase
            ) { buttonTextStyle ->
                Text(stringResource(id = if (isRegenerate) R.string.regenerate else R.string.generate), style = buttonTextStyle)
            }
            // a keyed call past about 10 s says so; nothing ends it but the sdk's deadline (decision 8)
            StillWorkingText(active = isGeneratingSeedphrase || isRegeneratingSeedphrase)
        }
    }

    if (generatedSeedphrase != null) {
        SeedphraseDisplayScreen(
            seedphrase = generatedSeedphrase,
            onConfirmed = {
                // a phrase confirmed saved: a new account's phrase is no longer pending (owner decision 10)
                settingsViewModel.seedphraseConfirmed()
                settingsViewModel.dismissSeedphraseDisplay()
                accountViewModel.refreshNetworkUser()
            },
            onBack = {
                settingsViewModel.dismissSeedphraseDisplay()
                accountViewModel.refreshNetworkUser()
            }
        )
    }

}

// the version as the version row shows it, which the release notes repeat
private fun displayVersion(version: String): String = version.ifEmpty { "0.0.0" }

// stateless presentation half of the settings screen: every value and
// callback is hoisted into the stateful composable above, which is what makes
// the previews at the bottom of this file possible
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(
    navController: NavController,
    clientId: String,
    currentPlan: Plan,
    shownPlan: ShownPlan = if (currentPlan == Plan.Supporter) ShownPlan.Pro else ShownPlan.Free,
    retryPlan: () -> Unit = {},
    notificationsAllowed: Boolean,
    notificationsPermanentlyDenied: Boolean,
    requestAllowNotifications: () -> Unit,
    // the "Trial reminder" switch (TrialReminders), on by default
    trialReminderEnabled: Boolean = true,
    setTrialReminderEnabled: (Boolean) -> Unit = {},
    // the Connection reminders switch (ReengageInAppOwner), in every arm of their test
    connectionReminders: Boolean = true,
    toggleConnectionReminders: () -> Unit = {},
    // the "Data and plan alerts" switch (DataPlanAlerts): their notifications, not their banners
    dataPlanAlerts: Boolean = true,
    toggleDataPlanAlerts: () -> Unit = {},
    // the "Send me product updates" row under Stay in touch (ProductUpdatesRow)
    productUpdatesRow: @Composable () -> Unit = {},
    // the "Send me earnings emails" row under it (EarningsEmailRow)
    earningsEmailRow: @Composable () -> Unit = {},
    // "Restore purchases" under the balance codes, on the Play build (RestorePurchasesRow)
    restorePurchasesRow: @Composable () -> Unit = {},
    provideControlMode: ProvideControlMode,
    setProvideControlMode: (ProvideControlMode) -> Unit,
    deviceName: String = "",
    deviceSpec: String = "",
    onEditDeviceName: () -> Unit = {},
    networkName: String? = null,
    // the account the plan is on (Sdk.planAccountName), under the plan; empty shows none
    planAccountName: String = "",
    setShowDeleteAccountDialog: (Boolean) -> Unit = {},
    showDeleteAccountDialog: Boolean,
    deleteAccount: (onSuccess: (signedOutDevice: com.bringyour.sdk.DeviceLocal, deletedNetworkId: String?) -> Unit, onFailure: (DeleteAccountOutcome.Failed) -> Unit, anyway: Boolean) -> Unit,
    isDeletingAccount: Boolean,
    // the delete dialog's warning about store subscriptions, the sdk's
    // (DeleteAccountWarning), and each subscription's cancel page
    deleteAccountWarning: DeleteAccountWarning = DeleteAccountWarning(checking = false),
    openSubscriptionCancelPage: (store: String, onPage: (PortalPage) -> Unit) -> Unit = { _, onPage -> PortalPages.unavailable(onPage) },
    // leads to a Team that the dialog names, null where the app has no page of it
    openTeam: ((networkId: String) -> Unit)? = null,
    // the sign-ins at other companies the deletion ends first
    deleteAccountConnections: DeleteAccountConnections = DeleteAccountConnections.None,
    routeLocal: Boolean,
    toggleRouteLocal: () -> Unit,
    snackbarHostState: SnackbarHostState,
    signAndVerifySeekerHolder: () -> Unit,
    isSeekerHolder: Boolean,
    version: String,
    // opens the bundled release notes from the version row; null leaves the
    // row plain text, when the app has no note it can read
    onOpenReleaseNotes: (() -> Unit)? = null,
    allowProvideCell: Boolean,
    toggleProvideCell: () -> Unit,
    providePowerMode: ProvidePowerMode = ProvidePowerMode.DEFAULT,
    setProvidePowerMode: (ProvidePowerMode) -> Unit = {},
    // the sharing limits and this month's sharing (ProvideShareLimitsPicker)
    provideShareLimits: ProvideShareLimits? = null,
    provideShareStatus: ProvideShareStatus? = null,
    setProvideShareLimits: (maxBytesPerSecond: Long, monthlyByteCount: Long) -> Unit = { _, _ -> },
    authCodeCreate: () -> Unit,
    authCode: String?,
    isCreatingAuthCode: Boolean,
    setDisplayAuthCodeDialog: (Boolean) -> Unit,
    provideIndicatorColor: Color,
    provideIndicatorRingColor: Color? = null,
    // Manage subscription's billing portal, made on the tap (PortalPage)
    openStripePortal: (onPage: (PortalPage) -> Unit) -> Unit = PortalPages.unavailable,
    currentStore: String? = null,
    // the lines under the plan row (PaymentPastDueNotice, TrialStatusLine)
    planNotices: @Composable () -> Unit = {},
    authMethods: List<String>,
    onRemoveAuthMethod: (String) -> Unit,
    onAddAuthMethodClick: () -> Unit,
    // the email row's Change email, while the account has an email sign-in
    emailChangeAvailable: Boolean = false,
    onChangeEmailClick: () -> Unit = {},
    hasSeedphrase: Boolean,
    // a new account's recovery phrase was never confirmed saved (owner decision 10)
    showRecoveryPhraseOffered: Boolean = false,
    isGeneratingSeedphrase: Boolean,
    isRegeneratingSeedphrase: Boolean,
    onSeedphraseActionClick: (SeedphraseAction) -> Unit,
    mockLocationEnabled: Boolean = false,
    mockLocationSetupComplete: Boolean = false,
    mockLocationStatus: MockLocationStatus = MockLocationStatus.DISABLED,
    mockLocationTarget: MockLocationTarget? = null,
    onToggleMockLocation: () -> Unit = {},
    onOpenMockLocationGuide: () -> Unit = {},
    showCloudProxyEntry: Boolean = false,
    // what the entry says and opens: a Sdk.HostedProxiesEntry constant
    cloudProxyEntry: String = Sdk.HostedProxiesEntryUnchanged,
    onCloudProxyClick: () -> Unit = {},
    // Export Logs and View Logs, under Developer (LogExport.kt,
    // LogViewerScreen.kt)
    exportingLogs: Boolean = false,
    onExportLogs: () -> Unit = {},
    onViewLogs: () -> Unit = {},
    // the Rate URnetwork row under Stay in touch, in the five-tab shell
    // alone (Q-UI-16); null leaves it out
    openRateUrnetwork: (() -> Unit)? = null,
    // the sidecar's pages, in the five-tab shell alone; null leaves them out
    sidecarSettings: SidecarSettingsLinks? = null,
    // the way to what a removed device left to confirm, null for none
    settingsToConfirm: (@Composable () -> Unit)? = null,
) {

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val application = context.applicationContext as? MainApplication
    // outlives the delete dialog, which closes before the failure snackbar shows
    val deleteAccountScope = rememberCoroutineScope()


    val depinHubStr = "DePIN Hub"
    val depinHubLink = "https://depinhub.io/projects/urnetwork"
    val seekerLink = "https://ur.io/seeker"

    Scaffold(
        snackbarHost = {
            URSnackbarHost(hostState = snackbarHostState)
        },
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(id = R.string.settings),
                        style = TopBarTitleTextStyle
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(id = R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = PageBackground
                ),
                actions = {},
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .tabletReadableColumn()
                .verticalScroll(rememberScrollState())
                .padding(KitSpace.l)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(id = R.string.settings), style = MaterialTheme.typography.headlineSmall)
            }
            Spacer(modifier = Modifier.height(64.dp))

            /**
             * Client ID
             */
            URTextInputLabel(
                text = stringResource(id = R.string.client_id)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        MediumOverlay,
                        shape = KitShape.group
                    )
                    .clickable {
                        clipboardManager.setText(AnnotatedString(clientId))
                    }
                    .padding(horizontal = KitSpace.m, vertical = KitSpace.m),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,

            ) {
                Text(
                    clientId,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted
                )

                Icon(
                    painter = painterResource(id = R.drawable.content_copy),
                    contentDescription = stringResource(id = R.string.copy),
                    tint = TextMuted,
                    modifier = Modifier.width(16.dp)
                )
            }

            Spacer(modifier = Modifier.height(KitSpace.xxl))


            /**
             * Auth code
             */
            URTextInputLabel(stringResource(id = R.string.account))
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(id = R.string.auth_code),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )

                URTextButton(contentPadding = PaddingValues(horizontal = KitSpace.none, vertical = KitSpace.s), onClick = {
                    authCodeCreate()
                    setDisplayAuthCodeDialog(true)
                }) {
                    Text(
                        stringResource(id = R.string.create),
                    )
                }
            }
            Text(
                stringResource(id = R.string.auth_code_expires),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )

            Spacer(modifier = Modifier.height(KitSpace.l))

            /**
             * Balance codes link
             */
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        navController.navigate(Route.BalanceCodes)
                    }
                    .padding(vertical = KitSpace.s)
                ,
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(id = R.string.balance_codes_link),
                    style = MaterialTheme.typography.bodyMedium,
                )

                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = TextFaint
                )
            }

            restorePurchasesRow()

            Spacer(modifier = Modifier.height(KitSpace.xxl))

            /**
             * Seedphrase
             */
            URTextInputLabel(text = stringResource(id = R.string.seedphrase))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = KitSpace.s),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(id = if (hasSeedphrase) R.string.regenerate_seedphrase else R.string.generate_seedphrase),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if ((hasSeedphrase && isRegeneratingSeedphrase) || (!hasSeedphrase && isGeneratingSeedphrase)) {
                        KitSpinner(null)
                    } else {
                        URTextButton(contentPadding = PaddingValues(horizontal = KitSpace.none, vertical = KitSpace.s), onClick = {
                            onSeedphraseActionClick(
                                if (hasSeedphrase) SeedphraseAction.REGENERATE else SeedphraseAction.GENERATE
                            )
                        }) {
                            Text(
                                stringResource(id = if (hasSeedphrase) R.string.regenerate else R.string.generate),
                            )
                        }
                    }
                }
            }
            Text(
                stringResource(id = R.string.a_seedphrase_lets_you_recover_your_account),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
            if (showRecoveryPhraseOffered) {
                // the first phrase isn't kept: a new one, through Regenerate (owner decision 10)
                Spacer(modifier = Modifier.height(KitSpace.s))
                Text(
                    stringResource(id = R.string.seedphrase_unconfirmed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
                URTextButton(contentPadding = PaddingValues(horizontal = KitSpace.none, vertical = KitSpace.s), onClick = { onSeedphraseActionClick(SeedphraseAction.SHOW) }) {
                    Text(stringResource(id = R.string.seedphrase_show))
                }
            }

            Spacer(modifier = Modifier.height(KitSpace.xxl))

            /**
             * Sign-In Methods
             */
            URTextInputLabel(text = stringResource(id = R.string.sign_in_methods))

            authMethods.forEach { method ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = KitSpace.s),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        methodDisplayName(method),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // a verified change of the email sign-in, with a code to each address
                        if (method == "email" && emailChangeAvailable) {
                            URTextButton(contentPadding = PaddingValues(horizontal = KitSpace.none, vertical = KitSpace.s), onClick = onChangeEmailClick) {
                                Text(
                                    stringResource(id = R.string.email_change),
                                )
                            }
                        }

                        // removing the last method would permanently lock the
                        // account after logout -- keep at least one way to sign in
                        if (authMethods.size > 1) {
                            URTextButton(contentPadding = PaddingValues(horizontal = KitSpace.none, vertical = KitSpace.s), onClick = { onRemoveAuthMethod(method) }) {
                                Text(
                                    stringResource(id = R.string.remove),
                                    color = TextDanger
                                )
                            }
                        }
                    }
                }
            }

            URTextButton(contentPadding = PaddingValues(horizontal = KitSpace.none, vertical = KitSpace.s), onClick = onAddAuthMethodClick) {
                Text(
                    stringResource(id = R.string.add_sign_in_method),
                )
            }

            Spacer(modifier = Modifier.height(KitSpace.xxl))

            /**
             * General
             */
            URTextInputLabel(stringResource(id = R.string.general))

            /**
             * Battery optimization
             */

            // the switch's 48 dp touch target fills the rest
            Spacer(modifier = Modifier.height(KitSpace.xs))

            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(id = R.string.ignore_battery_optimizations),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )

                BatteryOptimizationToggle()

            }

            Row {
                Text(
                    stringResource(
                        id = if (supportsBatteryOptimizationExemption()) {
                            R.string.disable_ignore_battery_settings_hint
                        } else {
                            R.string.battery_optimization_settings_hint
                        }
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }

            /**
             * The app's language (Android 13 and later)
             */
            AppLanguageSettingsRow()

            /**
             * Appearance: dark, light, or the device's (Auto)
             */
            AppearanceSettingsRow()

            if (sidecarSettings != null) {
                Spacer(modifier = Modifier.height(KitSpace.xxl))
                settingsToConfirm?.let {
                    it()
                    Spacer(modifier = Modifier.height(KitSpace.l))
                }
                SidecarSettings(sidecarSettings)
            }

            Spacer(modifier = Modifier.height(KitSpace.xxl))

            /**
             * Device name and spec
             */
            URTextInputLabel(text = stringResource(id = R.string.device))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onEditDeviceName() }
                    .padding(vertical = KitSpace.xs),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(id = R.string.device_name_label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        deviceName.ifEmpty { "—" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                    Spacer(modifier = Modifier.width(KitSpace.s))
                    Icon(
                        Icons.Filled.Edit,
                        contentDescription = stringResource(id = R.string.edit_device_name),
                        tint = TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(KitSpace.m))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = KitSpace.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(id = R.string.device_spec_label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.width(KitSpace.l))
                // the spec string can be very long; keep it to one ellipsized line
                Text(
                    deviceSpec.ifEmpty { "—" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(KitSpace.m))

            /**
             * Manage devices: the network's devices and hosted proxies, each
             * removable to free a slot of the plan
             */
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        navController.navigate(Route.ManageDevices)
                    }
                    .padding(vertical = KitSpace.s)
                    .testTag("acceptance.settings_manage_devices"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(id = R.string.manage_devices),
                    style = MaterialTheme.typography.bodyMedium,
                )

                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = TextFaint
                )
            }

            Spacer(modifier = Modifier.height(KitSpace.xxl))

            URTextInputLabel(text = stringResource(id = R.string.connections))

            ProvideControlModePicker(
                provideControlMode,
                setProvideControlMode,
                provideIndicatorColor,
                provideIndicatorRingColor
            )

            // the switch's 48 dp touch target fills the rest
            Spacer(modifier = Modifier.height(KitSpace.xs))

            /**
             * Allow providing on cell networks
             */
            ProvideCellPicker(
                allowProvideCell = allowProvideCell,
                toggleProvideCell = toggleProvideCell
            )

            // the switch's 48 dp touch target fills the rest
            Spacer(modifier = Modifier.height(KitSpace.xs))

            /**
             * Providing on battery: keep providing, pause in Battery Saver
             * (the default), or pause until charging
             */
            ProvidePowerModePicker(
                providePowerMode = providePowerMode,
                setProvidePowerMode = setProvidePowerMode
            )

            // the radio buttons' 48 dp touch targets fill the rest
            Spacer(modifier = Modifier.height(KitSpace.xs))

            /**
             * Sharing limits: the most this device shares with others, by
             * speed and by month, and this month's sharing
             */
            ProvideShareLimitsPicker(
                provideShareLimits = provideShareLimits,
                provideShareStatus = provideShareStatus,
                setProvideShareLimits = setProvideShareLimits
            )

            // the switch's 48 dp touch target fills the rest
            Spacer(modifier = Modifier.height(KitSpace.xs))

            /**
             * Kill switch
             */
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(id = R.string.kill_switch),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )

                    InfoIconWithOverlay(
                        contentDescription = stringResource(
                            id = R.string.show_kill_switch_exception
                        )
                    ) {
                        Column {
                            Text(
                                stringResource(id = R.string.kill_switch_exception),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(KitSpace.s))
                            // the tunnel captures every public destination of both
                            // families (the sdk's routes, VpnRoutes.kt), so the only
                            // public-route exception is SMTP on port 25
                            Text(
                                stringResource(id = R.string.kill_switch_exception_smtp_detail),
                                style = MaterialTheme.typography.bodySmall,
                                color = BlueLight
                            )
                            Spacer(modifier = Modifier.height(KitSpace.s))
                            Text(
                                stringResource(id = R.string.kill_switch_exception_unrecognized_encrypted),
                                style = MaterialTheme.typography.bodySmall,
                                color = BlueLight
                            )
                        }
                    }
                }

                URSwitch(
                    checked = !routeLocal,
                    toggle = {
                        toggleRouteLocal()
                    },
                )
            }

            // no spacer: the two switches' 48 dp touch targets space these rows

            /**
             * Device location sync (the mock location provider setup guide)
             */
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                onOpenMockLocationGuide()
                            }
                            .padding(vertical = KitSpace.s),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(id = R.string.mock_location_settings_row),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )

                        Spacer(modifier = Modifier.width(KitSpace.xs))

                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = TextFaint
                        )
                    }

                    // ORPHANED is not a togglable state: the test providers are
                    // stuck until URnetwork is re-selected in developer options
                    // and cleanup retries itself, so a switch that still reads "on"
                    // would be lying. Every other state stays tappable — an
                    // incomplete setup reaches the guide through this switch.
                    URSwitch(
                        checked = mockLocationEnabled &&
                                mockLocationStatus != MockLocationStatus.ORPHANED,
                        enabled = mockLocationStatus != MockLocationStatus.ORPHANED,
                        toggle = onToggleMockLocation,
                    )
                }

                val statusSubtitle = when {
                    mockLocationStatus == MockLocationStatus.ORPHANED ->
                        stringResource(id = R.string.mock_location_status_stuck)
                    mockLocationStatus == MockLocationStatus.ERROR_TRANSIENT ->
                        stringResource(id = R.string.mock_location_status_retrying)
                    mockLocationEnabled && !mockLocationSetupComplete ->
                        stringResource(id = R.string.mock_location_needs_setup)
                    mockLocationStatus == MockLocationStatus.ACTIVE && mockLocationTarget != null ->
                        stringResource(id = R.string.mock_location_active, mockLocationTarget.label)
                    mockLocationStatus == MockLocationStatus.ELIGIBLE && mockLocationEnabled ->
                        stringResource(id = R.string.mock_location_waiting_for_provider)
                    else -> null
                }

                if (statusSubtitle != null) {
                    // the two failure states are the only red ones; the rest of
                    // the chain is progress, not a problem
                    val statusIsError = mockLocationStatus == MockLocationStatus.ORPHANED ||
                            mockLocationStatus == MockLocationStatus.ERROR_TRANSIENT
                    Text(
                        statusSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (statusIsError)
                            MaterialTheme.colorScheme.error
                        else
                            TextMuted
                    )
                }
            }

            // the switch's 48 dp touch target fills the rest
            Spacer(modifier = Modifier.height(KitSpace.m))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        navController.navigate(Route.BlockedRegions)
                    }
                    .padding(vertical = KitSpace.s)
                ,
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(id = R.string.blocked_locations),
                    style = MaterialTheme.typography.bodyMedium,
                )

                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = TextFaint
                )
            }

            Spacer(modifier = Modifier.height(KitSpace.l))

            /**
             * Excluded exit locations: places, such as a US state, that
             * automatic and collection picks avoid
             */
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        navController.navigate(Route.ExcludedExitLocations)
                    }
                    .padding(vertical = KitSpace.s),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(id = R.string.excluded_exit_locations),
                    style = MaterialTheme.typography.bodyMedium,
                )

                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = TextFaint
                )
            }

            Spacer(modifier = Modifier.height(KitSpace.l))

            /**
             * VLESS: a VLESS server this network space also dials through
             */
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        navController.navigate(Route.Vless)
                    }
                    .padding(vertical = KitSpace.s),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(id = R.string.vless),
                    style = MaterialTheme.typography.bodyMedium,
                )

                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = TextFaint
                )
            }

            Spacer(modifier = Modifier.height(KitSpace.l))

            /**
             * Hotspot proxy: devices on this phone's hotspot or USB tethering
             * use URnetwork through a proxy on the phone (HotspotProxyScreen)
             */
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        navController.navigate(Route.HotspotProxy)
                    }
                    .padding(vertical = KitSpace.s),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(id = R.string.hotspot_proxy),
                        style = MaterialTheme.typography.bodyMedium,
                    )

                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = TextFaint
                    )
                }

                Text(
                    stringResource(id = R.string.hotspot_proxy_row_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }

            // Run URnetwork as a cloud proxy instead of the VPN (P150): opens
            // ur.io/app/proxies, where the HTTPS proxy is always on and the
            // WireGuard, OpenVPN and SOCKS profiles are available on Pro. Hidden
            // for guests (no account). "Use on a TV, console or router" (owner
            // D7, 2026-12-15): the title and note are the other apps' proxies row
            // strings, so the entry reads the same on every platform. The note
            // follows what the server reports of hosted proxies (cloudProxyEntry).
            if (showCloudProxyEntry) {
                Spacer(modifier = Modifier.height(KitSpace.l))

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCloudProxyClick() }
                            .padding(vertical = KitSpace.s),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(id = R.string.use_on_tv_console_router),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            modifier = Modifier.testTag("acceptance.cloud_proxy_entry")
                        )

                        // decorative: the note below says the row opens the
                        // browser, or that a hosted proxy needs Pro
                        if (CloudProxy.entryOpensUpgrade(cloudProxyEntry)) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = TextFaint
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Outbound,
                                contentDescription = null,
                                tint = TextMuted
                            )
                        }
                    }

                    Text(
                        stringResource(id = CloudProxy.entryNoteId(cloudProxyEntry)),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(KitSpace.xxl))

            // allow notifications
            URTextInputLabel(text = stringResource(id = R.string.notifications_label))
            val notificationsAllowable = !notificationsAllowed && !notificationsPermanentlyDenied
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(id = R.string.receive_notifications),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (notificationsAllowable) TextPrimary else TextMuted
                )

                URSwitch(
                    checked = notificationsAllowed,
                    enabled = notificationsAllowable,
                    toggle = {
                        requestAllowNotifications()
                    },
                )
            }

            Text(
                if (notificationsPermanentlyDenied || notificationsAllowed) stringResource(id = R.string.update_notification_settings) else "",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
            if (sidecarSettings != null && notificationsAllowed) {
                Text(
                    stringResource(id = R.string.sidecar_notice_late),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }

            Spacer(modifier = Modifier.height(KitSpace.m))

            // a local notification 2 days before a free trial ends
            // (TrialReminders): on unless turned off here; without the
            // notification permission above it is skipped quietly
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(id = R.string.settings_trial_reminder),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    Text(
                        stringResource(id = R.string.settings_trial_reminder_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }

                Spacer(modifier = Modifier.width(KitSpace.l))

                URSwitch(
                    checked = trialReminderEnabled,
                    toggle = {
                        setTrialReminderEnabled(!trialReminderEnabled)
                    },
                )
            }

            // the switch's 48 dp touch target fills the rest
            Spacer(modifier = Modifier.height(KitSpace.s))

            /**
             * Connection reminders: a notification after 14 and 30 days
             * without a connection (ReengageInAppOwner). They need
             * notifications allowed above, and never ask for them
             */
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(id = R.string.reengage_reminders_setting_title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = KitSpace.s)
                )

                URSwitch(
                    checked = connectionReminders,
                    toggle = {
                        toggleConnectionReminders()
                    },
                )
            }

            Text(
                stringResource(id = R.string.reengage_reminders_setting_description),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )

            Spacer(modifier = Modifier.height(KitSpace.m))

            // Data and plan alerts (DataPlanAlerts, owner D4): a
            // notification when today's free data is nearly used, and when a
            // year of Pro that will not renew is 14 days from its end. On
            // unless turned off here; it never asks for the permission
            // above, and the connect screen's banners show either way
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(id = R.string.settings_data_plan_alerts),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    Text(
                        stringResource(id = R.string.settings_data_plan_alerts_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }

                Spacer(modifier = Modifier.width(KitSpace.l))

                URSwitch(
                    checked = dataPlanAlerts,
                    toggle = {
                        toggleDataPlanAlerts()
                    },
                )
            }

            Spacer(modifier = Modifier.height(KitSpace.xxl))

            // product updates is an account email preference: a flag on the
            // network account, and for a network with no email login the
            // address they go to, which the user types and confirms. The
            // earnings email under it is one too, drawn only for a network
            // with an email login, where it goes
            URTextInputLabel(text = stringResource(id = R.string.stay_in_touch))

            productUpdatesRow()

            earningsEmailRow()

            // under the plain tick or the earnings email row, the switch's
            // 48 dp touch target fills the rest; 14 dp stays clear for the
            // touch area of the 20 dp link button below
            Spacer(modifier = Modifier.height(KitSpace.m))

            // the feedback survey, in the five-tab shell, where the Support tab
            // is the conversation with support (Q-UI-16)
            if (openRateUrnetwork != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = openRateUrnetwork)
                        .padding(vertical = KitSpace.s),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(id = R.string.settings_rate_urnetwork),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = TextFaint,
                    )
                }

                Spacer(modifier = Modifier.height(KitSpace.l))
            }

            // one row per support contact; the email comes first since Discord is unreachable in some regions
            SupportContact.settingsLinks.forEachIndexed { index, link ->

                if (0 < index) {
                    Spacer(modifier = Modifier.height(KitSpace.l))
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {

                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(
                                id = if (link == SupportContact.emailLink) {
                                    R.string.email_support_at
                                } else {
                                    R.string.join_community_discord
                                }
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.width(KitSpace.xs))
                        Text(
                            link.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = BlueMedium,
                            modifier = Modifier.clickable {
                                openSupportUri(context, link.uri)
                            }
                        )
                    }
                    IconButton(
                        onClick = {
                            openSupportUri(context, link.uri)
                        },
                        modifier = Modifier.size(20.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Outbound,
                            contentDescription = link.text,
                            tint = TextMuted,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(KitSpace.l))

            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {

                    Image(
                        painter = painterResource(id = R.drawable.depin_hub),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        contentScale = ContentScale.Fit
                    )

                    Spacer(modifier = Modifier.width(KitSpace.xs))

                    Text(
                        text = buildAnnotatedString {
                            val fullText = stringResource(R.string.verified_project_on,
                                depinHubStr)
                            val startIndex = fullText.indexOf(depinHubStr)

                            append(fullText.substring(0, startIndex))
                            withStyle(style = SpanStyle(color = BlueMedium)) {
                                append(depinHubStr)
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )

                }

                IconButton(
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, depinHubLink.toUri())
                        context.startActivity(intent)
                    },
                    modifier = Modifier.size(20.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Outbound,
                        contentDescription = depinHubStr,
                        tint = TextMuted,
                    )
                }
            }

            Spacer(modifier = Modifier.height(KitSpace.xxl))


            /**
             * Plan
             */
            URTextInputLabel(text = stringResource(id = R.string.plan))
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {

                    // before the server answers, a spinner or the read's retry,
                    // never Free (support inbox 4074)
                    ShownPlanName(
                        shownPlan = shownPlan,
                        retryPlan = retryPlan,
                        style = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                    )


                    if (shownPlan.sellsPro) {
                        InfoIconWithOverlay() {
                            Column() {

                                Text(
                                    proBenefits(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = BlueLight
                                )

                                Spacer(modifier = Modifier.height(KitSpace.l))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            navController.navigateToUpgrade(Sdk.PaywallEntryPointGetPro)
                                        },
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        stringResource(id = R.string.become_supporter),
                                        style = KitType.caption.copy(fontWeight = KitType.strong, color = BlueLight)
                                    )
                                    Icon(imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = null,
                                        tint = BlueLight,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (shownPlan.sellsPro) {
                    // the free plan's plan row offers Pro in the Get Pro words, not "Change" (owner 2026-12-21)
                    Text(
                        stringResource(id = R.string.get_pro),
                        style = KitType.body.copy(color = BlueMedium),
                        modifier = Modifier.clickable {
                            navController.navigateToUpgrade(Sdk.PaywallEntryPointGetPro)
                        }
                    )
                }

                if (currentPlan == Plan.Supporter) {

                    // a one-time crypto payment does not renew and has nothing to manage
                    // (src/cryptoPay); otherwise the flavor's manage button
                    SubscriptionManageLine(currentStore = currentStore, openStripePortal = openStripePortal)

                }
            }

            // which account the plan is on (support inbox 6546)
            PlanAccountNameLine(name = planAccountName)

            // a payment that did not go through, and the free trial's status,
            // under the manage line
            planNotices()

            // the free plan's info icon makes its row 48 dp tall, 14 dp of it
            // below the text
            Spacer(modifier = Modifier.height(if (shownPlan.sellsPro) KitSpace.l else KitSpace.xxl))

            /**
            * Version
             */
            URTextInputLabel(stringResource(id = R.string.developer))

            // the logs "send feedback with logs" uploads, to the share sheet
            // (LogExport.kt), and their last lines (LogViewerScreen.kt)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !exportingLogs, onClick = onExportLogs)
                    .padding(vertical = KitSpace.s),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(id = R.string.export_logs),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (exportingLogs) {
                    KitSpinner(null, size = KitSpace.icon)
                } else {
                    Icon(
                        Icons.Filled.Share,
                        contentDescription = null,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onViewLogs)
                    .padding(vertical = KitSpace.s),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(id = R.string.view_logs),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = TextFaint,
                )
            }

            // the five-tab shell has them in Account
            if (sidecarSettings == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            navController.navigate(Route.Developer)
                        }
                        .padding(vertical = KitSpace.s),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(id = R.string.dev_open_tools),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = TextFaint,
                    )
                }
            }

            Spacer(modifier = Modifier.height(KitSpace.l))

            /**
             * Version. The label and the version are one row, which opens the
             * bundled release notes (ReleaseNotesSheet) when the app has a note
             * it can read. It is 48 dp tall to touch whether or not it opens
             * anything, so its box stays put when the note loads; the room
             * above and below its text replaces 4 dp of each spacer around it.
             * Copy stands in the row, for a report that has to name the version
             */
            val releaseNotesLabel = stringResource(id = R.string.release_notes)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (onOpenReleaseNotes != null) {
                            Modifier.clickable(
                                onClickLabel = releaseNotesLabel,
                                role = Role.Button,
                                onClick = onOpenReleaseNotes,
                            )
                        } else {
                            Modifier
                        }
                    )
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    URTextInputLabel(stringResource(id = R.string.version_info))
                    Text(
                        displayVersion(version),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                }
                IconButton(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(displayVersion(version)))
                        // from android 13 the system confirms a copy itself
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                            Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
                        }
                    },
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.content_copy),
                        contentDescription = stringResource(id = R.string.copy),
                        tint = TextMuted,
                        modifier = Modifier.width(16.dp)
                    )
                }
                if (onOpenReleaseNotes != null) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = TextFaint,
                    )
                }
            }

            Spacer(modifier = Modifier.height(KitSpace.m))

            /**
             * Protocol
             */
            val uriHandler = LocalUriHandler.current
            Text(
                stringResource(id = R.string.uses_ur_protocol),
                style = MaterialTheme.typography.bodyMedium,
                color = BlueMedium,
                modifier = Modifier.clickable {
                    uriHandler.openUri("https://ur.xyz")
                }
            )

            Spacer(modifier = Modifier.height(KitSpace.l))

            /**
             * Licenses
             */
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        navController.navigate(Route.Licenses)
                    }
                    .padding(vertical = KitSpace.s),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(id = R.string.licenses),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = TextFaint,
                )
            }

            // The Seeker/Saga data multiplier is promoted only on the Solana Mobile flavor.
            if (BuildConfig.BRINGYOUR_BUNDLE_STORE == "solana_dapp") {

            Spacer(modifier = Modifier.height(KitSpace.xl))

            /**
             * Seeker wallet holder
             */
            URTextInputLabel(stringResource(id = R.string.earning_multipliers))

            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(id = R.string.claim_multiplier),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )

                if (isSeekerHolder) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = stringResource(id = R.string.claim_confirmed),
                        tint = Green
                    )
                } else {

                    URTextButton(contentPadding = PaddingValues(horizontal = KitSpace.none, vertical = KitSpace.s), onClick = {
                        signAndVerifySeekerHolder()
                    }) {
                        Text(
                            stringResource(id = R.string.claim),
                        )
                    }
                }

            }

            Text(
                stringResource(id = R.string.connect_seeker_wallet),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )

            // the multiplier doubles points, free daily data and referral data; it does not grant Pro
            Text(
                stringResource(id = R.string.seeker_multiplier_benefit),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )

            Spacer(modifier = Modifier.height(KitSpace.l))

            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(id = R.string.learn_more_about_multiplier),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )

                IconButton(
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, seekerLink.toUri())
                        context.startActivity(intent)
                    },
                    modifier = Modifier.size(20.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Outbound,
                        contentDescription = stringResource(id = R.string.learn_more),
                        tint = TextMuted,
                    )
                }
            }
            } // end Solana-only seeker multiplier block

            Spacer(modifier = Modifier.height(KitSpace.xxl))

            Row{
                URButton(
                    onClick = {
                        setShowDeleteAccountDialog(true)
                    },
                    style = ButtonStyle.WARNING
                ) { buttonTextStyle ->
                    Text(
                        stringResource(id = R.string.delete_account_action),
                        style = buttonTextStyle
                    )
                }
            }

        }

        if (showDeleteAccountDialog) {
            // scoped to the dialog: closing it discards the entry, so the
            // next open starts empty rather than pre-confirmed
            var deleteConfirmText by remember(networkName) { mutableStateOf(TextFieldValue("")) }
            val requiresTypedName = DeleteAccountConfirmation.requiresTypedName(networkName)
            val deleteConfirmed = DeleteAccountConfirmation.confirms(networkName, deleteConfirmText.text)
            val deleteAccountFailedText = stringResource(id = R.string.error_deleting_account)
            // Only a successful check of the active personal scope can authorize this warning.
            val signIn = remember { application?.deviceManager?.jwtFlow?.value }
            val keyNetworkId = personalPayoutKey(
                signIn?.networkId?.idStr,
                member = signIn?.memberId != null,
                checkedPersonalScope = !deleteAccountWarning.checking && !deleteAccountWarning.checkFailed,
            )
            val keyReview = remember(keyNetworkId) {
                keyNetworkId?.let { BittensorKeySignOut.reviewDeletion(context, it) }
            }
            val keyNeedsBackup = keyReview?.needsBackup == true

            FoldSafeBasicAlertDialog(
                onDismissRequest = {
                    setShowDeleteAccountDialog(false)
                },
            ) {

                // scrolls when the subscriptions' warning makes it taller than the screen
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(KitSpace.dialog(LocalWindowLayout.current.widthDp))
                ) {


                    Row {
                        Text(
                            stringResource(id = R.string.delete_account_action),
                            style = MaterialTheme.typography.headlineSmall
                        )
                    }

                    Spacer(modifier = Modifier.height(KitSpace.s))

                    Row {
                        Text(
                            stringResource(id = R.string.sorry_to_see_you_go),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }

                    Spacer(modifier = Modifier.height(KitSpace.xs))

                    Row {
                        Text(
                            stringResource(id = R.string.delete_account_effect),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }

                    DeleteAccountStorage(deleteAccountWarning, enabled = !isDeletingAccount) { setShowDeleteAccountDialog(false) }

                    DeleteAccountTeams(
                        warning = deleteAccountWarning,
                        openTeam = openTeam?.let { open ->
                            { networkId ->
                                setShowDeleteAccountDialog(false)
                                open(networkId)
                            }
                        },
                        enabled = !isDeletingAccount,
                    )

                    if (keyNeedsBackup) {
                        Spacer(modifier = Modifier.height(KitSpace.s))

                        Row {
                            Text(
                                stringResource(id = R.string.bittensor_key_delete_account_message_2),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }

                    // the store subscriptions that will bill the network
                    // again, before the confirmation
                    DeleteAccountSubscriptionWarning(
                        warning = deleteAccountWarning,
                        openCancelPage = openSubscriptionCancelPage,
                    )

                    DeleteAccountConnectionsList(deleteAccountConnections)

                    if (requiresTypedName) {
                        Spacer(modifier = Modifier.height(KitSpace.m))

                        Row {
                            Text(
                                stringResource(
                                    id = R.string.delete_account_type_network_name,
                                    networkName ?: ""
                                ),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }

                        Spacer(modifier = Modifier.height(KitSpace.s))

                        URTextInput(
                            value = deleteConfirmText,
                            onValueChange = { deleteConfirmText = it },
                            label = null,
                            placeholder = networkName ?: "",
                            // network names are lowercase identifiers;
                            // an auto-capitalised or auto-corrected
                            // entry would never match
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.None,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Done
                            ),
                            enabled = !isDeletingAccount,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(modifier = Modifier.height(KitSpace.l))

                    if (keyNeedsBackup) {
                        URButton(
                            onClick = {
                                setShowDeleteAccountDialog(false)
                                BittensorKeyScreenRequests.request(keyReview?.owner)
                            },
                            enabled = !isDeletingAccount,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("acceptance.account.delete.backUpFirst")
                        ) { buttonTextStyle ->
                            Text(
                                stringResource(id = R.string.bittensor_key_back_up_first),
                                style = buttonTextStyle
                            )
                        }

                        Spacer(modifier = Modifier.height(KitSpace.s))
                    }

                    // waits while the sdk checks the subscriptions and this device its sign-ins
                    val deleteEnabled = deleteConfirmed && !isDeletingAccount && !deleteAccountWarning.checking &&
                        deleteAccountConnections.canDelete
                    val askForDeletion: (Boolean) -> Unit = { anyway ->
                        deleteAccount(
                            { signedOutDevice, committedNetworkId ->
                                setShowDeleteAccountDialog(false)

                                if (keyReview != null && deletedPayoutKey(keyReview.networkId, committedNetworkId) != null) {
                                    BittensorKeySignOut.forgetNetwork(context, keyReview)
                                }

                                // only the deleted account signs out: by the
                                // server's answer it may be signed out already,
                                // and the next account signed in
                                if (application?.logout(signedOutDevice) == true) {
                                    val intent = Intent(context, LoginActivity::class.java)
                                    context.startActivity(intent)

                                    (context as? Activity)?.finish()
                                }

                            },
                            { failed ->
                                // the account still exists: stay signed in, say why
                                setShowDeleteAccountDialog(false)
                                val reason = DeleteAccountOutcome.failureMessage(deleteAccountFailedText, failed)
                                val message = failed.ownerTransfer?.let {
                                    reason + "\n" + context.getString(R.string.delete_account_last_owner, it.networkName, it.networkId)
                                } ?: reason
                                deleteAccountScope.launch {
                                    snackbarHostState.showSnackbar(
                                        message = message,
                                        withDismissAction = true,
                                        duration = SnackbarDuration.Indefinite
                                    )
                                }
                            },
                            anyway,
                        )
                    }

                    if (deleteAccountConnections.canDeleteAnyway) {
                        URButton(
                            onClick = { askForDeletion(true) },
                            style = ButtonStyle.SECONDARY,
                            enabled = deleteEnabled,
                            modifier = Modifier.fillMaxWidth()
                        ) { buttonTextStyle ->
                            Text(
                                stringResource(id = R.string.delete_account_connections_anyway),
                                style = buttonTextStyle
                            )
                        }

                        Spacer(modifier = Modifier.height(KitSpace.s))
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        URButton(
                            onClick = {
                                setShowDeleteAccountDialog(false)
                            },
                            style = ButtonStyle.SECONDARY,
                            enabled = !isDeletingAccount,
                            modifier = Modifier.weight(1f)
                        ) { buttonTextStyle ->
                            Text(
                                stringResource(id = R.string.cancel),
                                style = buttonTextStyle
                            )
                        }

                        URButton(
                            onClick = { askForDeletion(false) },
                            // one filled button: with a key to back up first, that one
                            style = if (keyNeedsBackup) ButtonStyle.WARNING else ButtonStyle.DESTRUCTIVE,
                            enabled = deleteEnabled,
                            isProcessing = isDeletingAccount,
                            modifier = Modifier.weight(1f)
                        ) { buttonTextStyle ->
                            Text(
                                stringResource(id = R.string.delete_account_action),
                                style = buttonTextStyle
                            )
                        }
                    }

                }

            }
        }

    }
}

/** Which Teams still need the person's signature, with the way to each. The person may go without giving it. */
@Composable
private fun DeleteAccountTeams(warning: DeleteAccountWarning, openTeam: ((networkId: String) -> Unit)?, enabled: Boolean) {
    warning.teams.forEach { team ->
        Spacer(modifier = Modifier.height(KitSpace.m))
        Text(stringResource(id = team.lineRes, pageName(team.name)), style = MaterialTheme.typography.bodyLarge)
        if (openTeam != null) {
            URTextButton(onClick = { openTeam(team.networkId) }, enabled = enabled, contentPadding = PaddingValues(horizontal = KitSpace.none, vertical = KitSpace.xs)) {
                Text(stringResource(id = R.string.provider_key_open, pageName(team.name)))
            }
        }
    }
    if (warning.teamsUnread) {
        Spacer(modifier = Modifier.height(KitSpace.m))
        Text(stringResource(id = R.string.delete_account_teams_unread), style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * The sign-ins at other companies that deleting the account ends first: those
 * it will end, or those a company did not, each with the page where the person
 * removes URnetwork themselves where the company ends no single sign-in.
 */
@Composable
internal fun DeleteAccountConnectionsList(connections: DeleteAccountConnections) {
    val uriHandler = LocalUriHandler.current
    val line = when (connections.stateId) {
        Sdk.SidecarAccountSignInsNone -> return
        Sdk.SidecarAccountSignInsReading -> R.string.delete_account_connections_checking
        Sdk.SidecarAccountSignInsUnread -> R.string.delete_account_connections_check_failed
        Sdk.SidecarAccountSignInsNotEnded -> R.string.delete_account_connections_not_ended
        else -> R.string.delete_account_connections
    }
    val reading = connections.stateId == Sdk.SidecarAccountSignInsReading
    Spacer(modifier = Modifier.height(KitSpace.m))
    Text(
        stringResource(id = line),
        style = if (reading || connections.canDeleteAnyway) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
        color = when {
            connections.canDeleteAnyway -> TextDanger
            reading -> TextMuted
            else -> Color.Unspecified
        }
    )
    connections.signIns.forEach { signIn ->
        Spacer(modifier = Modifier.height(KitSpace.xs))
        Text(
            if (signIn.account.isEmpty()) signIn.name
            else stringResource(id = R.string.delete_account_connections_row, signIn.name, signIn.account),
            style = MaterialTheme.typography.bodyMedium
        )
        if (signIn.page.isNotEmpty()) {
            URTextButton(
                onClick = { runCatching { uriHandler.openUri(signIn.page) } },
                contentPadding = PaddingValues(horizontal = KitSpace.none, vertical = KitSpace.xs),
            ) {
                Text(stringResource(id = R.string.delete_account_connections_page, signIn.name))
            }
        }
    }
}

/**
 * The delete dialog's warning about store subscriptions that will bill the
 * network again, the sdk's (DeleteAccountWarning): "checking" while the
 * delete button waits, the general caution when the check failed, and for
 * each subscription when it renews, whether deleting the account cancels it,
 * and its Cancel subscription link to the page the controller gives (a
 * Stripe billing portal is made on tap).
 */
@Composable
private fun DeleteAccountSubscriptionWarning(
    warning: DeleteAccountWarning,
    openCancelPage: (store: String, onPage: (PortalPage) -> Unit) -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val locale = LocalConfiguration.current.locales[0]
    // the store whose page is on its way, and the line of a page that did not
    // open (sign in again when the network credential stops the portal)
    var openingStore by remember { mutableStateOf<String?>(null) }
    var openFailedLine by remember { mutableStateOf<Int?>(null) }

    if (warning.checking) {
        Spacer(modifier = Modifier.height(KitSpace.s))
        Text(
            stringResource(id = R.string.delete_account_subscriptions_checking),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted
        )
        return
    }
    if (warning.checkFailed) {
        Spacer(modifier = Modifier.height(KitSpace.s))
        Text(
            stringResource(id = R.string.delete_account_subscriptions_check_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = TextDanger
        )
        return
    }
    if (!warning.showWarning) {
        return
    }
    warning.subscriptions.forEach { subscription ->
        val date = remember(subscription.periodEndTime, locale) {
            if (0 < subscription.periodEndTime) {
                SubscriptionStateText.date(subscription.periodEndTime, locale, TimeZone.getDefault())
            } else {
                "—"
            }
        }
        Spacer(modifier = Modifier.height(KitSpace.m))
        Text(
            stringResource(id = subscription.lineRes, date),
            style = MaterialTheme.typography.bodyLarge
        )
        Spacer(modifier = Modifier.height(KitSpace.xs))
        Text(
            stringResource(id = subscription.effectRes),
            style = MaterialTheme.typography.bodyMedium,
            color = if (subscription.deletionCancels) TextMuted else TextDanger
        )
        URTextButton(
            onClick = {
                openingStore = subscription.store
                openFailedLine = null
                openCancelPage(subscription.store) { page ->
                    openingStore = null
                    when (page) {
                        is PortalPage.Failed -> openFailedLine = page.line
                        is PortalPage.Opened -> runCatching { uriHandler.openUri(page.url) }.onFailure {
                            openFailedLine = R.string.subscription_portal_open_failed
                        }
                    }
                }
            },
            enabled = openingStore == null,
            contentPadding = PaddingValues(horizontal = KitSpace.none, vertical = KitSpace.xs),
        ) {
            Text(stringResource(id = R.string.site_sub_cancel))
        }
    }
    openFailedLine?.let { line ->
        Text(
            stringResource(id = line),
            style = MaterialTheme.typography.bodyMedium,
            color = TextDanger
        )
    }
}

@Preview
@Composable
internal fun SettingsScreenPreview() {
    val navController = rememberNavController()

    URNetworkTheme {
        SettingsScreen(
            navController,
            clientId = "0000abc0-1111-0000-a123-000000abc000",
            currentPlan = Plan.Basic,
            notificationsAllowed = true,
            notificationsPermanentlyDenied = false,
            requestAllowNotifications = {},
            productUpdatesRow = {
                ProductUpdatesRow(
                    state = ProductUpdatesRowState(showsEmail = true),
                    errorCode = "",
                    updating = false,
                    onCheckedChange = { _, _ -> },
                    onResend = {},
                )
            },
            provideControlMode = ProvideControlMode.AUTO,
            setProvideControlMode = {},
            showDeleteAccountDialog = false,
            setShowDeleteAccountDialog = {},
            deleteAccount = { _, _, _ -> },
            isDeletingAccount = false,
            routeLocal = false,
            toggleRouteLocal = {},
            snackbarHostState = remember { SnackbarHostState() },
            signAndVerifySeekerHolder = {},
            isSeekerHolder = false,
            version = "1.2.3",
            allowProvideCell = true,
            toggleProvideCell = {},
            authCodeCreate = {},
            authCode = null,
            isCreatingAuthCode = false,
            setDisplayAuthCodeDialog = {},
            provideIndicatorColor = Green,
            authMethods = listOf("email"),
            onRemoveAuthMethod = {},
            onAddAuthMethodClick = {},
            hasSeedphrase = false,
            isGeneratingSeedphrase = false,
            isRegeneratingSeedphrase = false,
            onSeedphraseActionClick = {},
        )
    }
}

@Composable
fun BatteryOptimizationToggle() {
    val context = LocalContext.current
    var isIgnored by remember { mutableStateOf(false) }

    // Check status when the screen resumes
    // we can't get "allow" or "deny" response when we fire the activity
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                isIgnored = powerManager.isIgnoringBatteryOptimizations(context.packageName)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // the switch reflects the system state; the app cannot change it itself,
    // so a tap asks for the exemption or opens the system setting
    // (batteryOptimizationAction), and the state is re-read on resume
    URSwitch(
        checked = isIgnored,
        toggle = {
            performBatteryOptimizationAction(context, isIgnored)
        }
    )
}

@Preview
@Composable
private fun SettingsScreenSupporterPreview() {
    val navController = rememberNavController()
    URNetworkTheme {
        SettingsScreen(
            navController,
            clientId = "0000abc0-1111-0000-a123-000000abc000",
            currentPlan = Plan.Supporter,
            notificationsAllowed = true,
            notificationsPermanentlyDenied = false,
            requestAllowNotifications = {},
            provideControlMode = ProvideControlMode.AUTO,
            setProvideControlMode = {},
            showDeleteAccountDialog = false,
            setShowDeleteAccountDialog = {},
            deleteAccount = { _, _, _ -> },
            isDeletingAccount = false,
            routeLocal = false,
            toggleRouteLocal = {},
            snackbarHostState = remember { SnackbarHostState() },
            signAndVerifySeekerHolder = {},
            isSeekerHolder = false,
            version = "1.2.3",
            allowProvideCell = true,
            toggleProvideCell = {},
            authCodeCreate = {},
            authCode = null,
            isCreatingAuthCode = false,
            setDisplayAuthCodeDialog = {},
            provideIndicatorColor = Green,
            authMethods = listOf("email"),
            onRemoveAuthMethod = {},
            onAddAuthMethodClick = {},
            hasSeedphrase = false,
            isGeneratingSeedphrase = false,
            isRegeneratingSeedphrase = false,
            onSeedphraseActionClick = {},
        )
    }
}

@Preview
@Composable
private fun SettingsScreenNotificationsDisabledPreview() {
    val navController = rememberNavController()
    URNetworkTheme {
        SettingsScreen(
            navController,
            clientId = "0000abc0-1111-0000-a123-000000abc000",
            currentPlan = Plan.Supporter,
            notificationsAllowed = false,
            notificationsPermanentlyDenied = true,
            requestAllowNotifications = {},
            provideControlMode = ProvideControlMode.AUTO,
            setProvideControlMode = {},
            showDeleteAccountDialog = false,
            setShowDeleteAccountDialog = {},
            deleteAccount = { _, _, _ -> },
            isDeletingAccount = false,
            routeLocal = false,
            toggleRouteLocal = {},
            snackbarHostState = remember { SnackbarHostState() },
            signAndVerifySeekerHolder = {},
            isSeekerHolder = true,
            version = "1.2.3",
            allowProvideCell = true,
            toggleProvideCell = {},
            authCodeCreate = {},
            authCode = null,
            isCreatingAuthCode = false,
            setDisplayAuthCodeDialog = {},
            provideIndicatorColor = Green,
            authMethods = listOf("email"),
            onRemoveAuthMethod = {},
            onAddAuthMethodClick = {},
            hasSeedphrase = false,
            isGeneratingSeedphrase = false,
            isRegeneratingSeedphrase = false,
            onSeedphraseActionClick = {},
        )
    }
}

@Preview
@Composable
private fun SettingsScreenNotificationsAllowedPreview() {
    val navController = rememberNavController()
    URNetworkTheme {
        SettingsScreen(
            navController,
            clientId = "0000abc0-1111-0000-a123-000000abc000",
            currentPlan = Plan.Supporter,
            notificationsAllowed = false,
            notificationsPermanentlyDenied = false,
            requestAllowNotifications = {},
            provideControlMode = ProvideControlMode.AUTO,
            setProvideControlMode = {},
            showDeleteAccountDialog = false,
            setShowDeleteAccountDialog = {},
            deleteAccount = { _, _, _ -> },
            isDeletingAccount = false,
            routeLocal = false,
            toggleRouteLocal = {},
            snackbarHostState = remember { SnackbarHostState() },
            signAndVerifySeekerHolder = {},
            isSeekerHolder = false,
            version = "1.2.3",
            allowProvideCell = true,
            toggleProvideCell = {},
            authCodeCreate = {},
            authCode = null,
            isCreatingAuthCode = false,
            setDisplayAuthCodeDialog = {},
            provideIndicatorColor = Green,
            authMethods = listOf("email"),
            onRemoveAuthMethod = {},
            onAddAuthMethodClick = {},
            hasSeedphrase = false,
            isGeneratingSeedphrase = false,
            isRegeneratingSeedphrase = false,
            onSeedphraseActionClick = {},
        )
    }
}

/** The delete dialog over Settings, drawn from state alone. */
@Preview
@Composable
internal fun SettingsScreenDeleteAccountDialogPreview(
    warning: DeleteAccountWarning = DeleteAccountWarning(checking = false),
    networkName: String? = "ur_network",
) {
    val navController = rememberNavController()
    URNetworkTheme {
        SettingsScreen(
            navController,
            clientId = "0000abc0-1111-0000-a123-000000abc000",
            currentPlan = Plan.Supporter,
            notificationsAllowed = false,
            notificationsPermanentlyDenied = false,
            requestAllowNotifications = {},
            provideControlMode = ProvideControlMode.AUTO,
            setProvideControlMode = {},
            networkName = networkName,
            showDeleteAccountDialog = true,
            setShowDeleteAccountDialog = {},
            deleteAccount = { _, _, _ -> },
            isDeletingAccount = false,
            deleteAccountWarning = warning,
            routeLocal = false,
            toggleRouteLocal = {},
            snackbarHostState = remember { SnackbarHostState() },
            signAndVerifySeekerHolder = {},
            isSeekerHolder = false,
            version = "1.2.3",
            allowProvideCell = true,
            toggleProvideCell = {},
            authCodeCreate = {},
            authCode = null,
            isCreatingAuthCode = false,
            setDisplayAuthCodeDialog = {},
            provideIndicatorColor = Green,
            authMethods = listOf("email"),
            onRemoveAuthMethod = {},
            onAddAuthMethodClick = {},
            hasSeedphrase = false,
            isGeneratingSeedphrase = false,
            isRegeneratingSeedphrase = false,
            onSeedphraseActionClick = {},
        )
    }
}

// SHOW: Show recovery phrase, which regenerates (owner decision 10)
private enum class SeedphraseAction { GENERATE, REGENERATE, SHOW }

/** The recovery phrase dialog's line in this app's words, never a call's own text. */
internal fun seedphraseLineText(context: Context, line: SeedphraseLine): String = when (line) {
    // the server's refusal
    is SeedphraseLine.Words -> line.text
    SeedphraseLine.GenerateFailed -> context.getString(R.string.seedphrase_generate_failed)
    SeedphraseLine.RegenerateFailed -> context.getString(R.string.seedphrase_regenerate_failed)
    SeedphraseLine.NoApi -> context.getString(R.string.seedphrase_unable_to_connect)
    SeedphraseLine.RegenerateOutcomeUnknown -> context.getString(R.string.seedphrase_regenerate_outcome_unknown)
    SeedphraseLine.GenerateMade -> context.getString(R.string.seedphrase_generate_outcome_made)
    SeedphraseLine.GenerateOutcomeUnknown -> context.getString(R.string.seedphrase_generate_outcome_unknown)
    SeedphraseLine.Busy -> context.getString(R.string.api_error_busy)
    SeedphraseLine.SignInAgain -> context.getString(R.string.api_error_sign_in_again)
}
