package com.bringyour.network

import com.bringyour.network.ui.shared.viewmodels.offerForPlan
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.ProductDetailsResult
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.bringyour.network.ui.MainNavHost
import com.bringyour.network.ui.account.GuestAccount
import com.bringyour.network.ui.account.UpgradeEntry
import com.bringyour.network.ui.settings.SettingsViewModel
import com.bringyour.network.ui.shared.models.BundleStore
import com.bringyour.network.ui.shared.viewmodels.OverlayViewModel
import com.bringyour.network.ui.shared.viewmodels.PlanViewModel
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.network.ui.theme.AppAppearance
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.shared.enums.PlanType
import com.bringyour.network.ui.upgrade.PlayOwnedPlan
import com.bringyour.network.ui.upgrade.awaitPurchaseAccount
import com.bringyour.network.ui.upgrade.playPlanToReplace
import com.bringyour.network.ui.upgrade.playPurchaseErrorLine
import com.bringyour.sdk.Sdk
import com.bringyour.network.ui.wallet.EarningsViewModel
import com.bringyour.network.ui.wallet.SnWalletConnectExtras
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity: AppCompatActivity() {

    @Inject lateinit var jwtManager: JwtManager

    var requestPermissionLauncher : ActivityResultLauncher<String>? = null

    var vpnLauncher : ActivityResultLauncher<Intent>? = null

    // used for solana mobile adapter
    val activityResultSender = ActivityResultSender(this)

    // the location or page the last link asked for (takeLink)
    private var link by mutableStateOf(MainLink())

    // whether onCreate's work past the application state has run
    // (createWithApplicationState)
    private var createdWithApplicationState = false

    private val earningsViewModel: EarningsViewModel by viewModels()
    private val settingsViewModel: SettingsViewModel by viewModels()
    private val planViewModel: PlanViewModel by viewModels()
    private val subscriptionBalanceViewModel: SubscriptionBalanceViewModel by viewModels()
    private val overlayViewModel: OverlayViewModel by viewModels()

    private fun prepareVpnService() {
        val app = application as MainApplication
        // VpnService.prepare is a binder call that can wait seconds on a busy
        // system server: asked off the main thread on the VPN start queue
        // (VpnStartQueue), its consent intent comes back on the main thread,
        // and Android's request is shown once while it is up (askVpnConsent)
        askVpnConsent(
            queue = app.vpnStartQueue,
            prepare = { VpnService.prepare(this) },
            started = { lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) },
            wanted = { app.vpnRequestStart },
            consentLaunch = app.vpnConsentLaunch,
            launch = { intent -> checkNotNull(vpnLauncher) { "no VPN consent launcher" }.launch(intent) },
            start = { app.startVpnService() },
            onFailure = { e -> Log.e(TAG, "VPN prepare failed: ${e.message}", e) },
        )
    }

    fun requestPermissionsThenStartVpnService() {
        requestPermissionsThenStartVpnServiceWithRestart()
    }

    fun requestPermissionsThenStartVpnServiceWithRestart() {
        // Notification permission controls drawer visibility only. It is not a
        // prerequisite for starting the mandatory VPN foreground service.
        prepareVpnService()
    }

    override fun onCreate(savedInstanceState: Bundle?) {

        super.onCreate(savedInstanceState)
        // the appearance setting's theme for the window, from the start
        AppAppearance.apply(this)
        OpenMainScreens.opened(this) { handedOver ->
            takeLink(handedOver)
            confirmUpgrade(handedOver)
        }

        // immutable shadow
        val app = application as MainApplication

        // used in settings. Registered here: an activity registers before it
        // starts. A result that comes before the application state is ready
        // waits for it
        requestPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { isGranted ->
            app.whenApplicationStateReady(this) {
                settingsViewModel.onPermissionResult(isGranted, this)
                settingsViewModel.resetPermissionRequest()
            }
        }

        vpnLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            // the request is answered: the next start may show it again
            val unseen = app.vpnConsentLaunch.answered()
            if (result.resultCode == RESULT_OK) {
                app.whenApplicationStateReady(this) {
                    app.startVpnService()
                }
            } else {
                // declined: the connect it was asked for is cleared, and the
                // app's own starts do not ask again (vpnPermissionDeclined)
                app.whenApplicationStateReady(this) {
                    app.vpnPermissionDeclined(byAndroid = unseen)
                }
            }
        }

        // disable animation in if mobile or tablet
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        }

        // the main screens read the device: a process that starts here (a
        // task the system restores) draws its first frame without waiting for
        // the startup, and the creation continues once the saved session is
        // restored, at once when it already is (MainApplication's
        // applicationStartup)
        app.whenApplicationStateReady(this) {
            createWithApplicationState(app)
        }
    }

    /**
     * The rest of the creation, once the application state is ready
     * (onCreate), with the start's work when the screen started before it.
     */
    private fun createWithApplicationState(app: MainApplication) {
        // no signed-in device, as in a task the system restores after a
        // sign-out: the sign-in screen instead (SignInScreen)
        if (app.leaveMainScreenIfSignedOut(this)) {
            return
        }
        createdWithApplicationState = true
        app.finishMainScreenWhenAnotherSignsIn(this)

        val bundleStore = app.device?.networkSpace?.store?.let { BundleStore.fromString(value = it) }

        val animateIn = intent.getBooleanExtra("ANIMATE_IN", false)
        takeLink(intent)

        // the theme again, now that the state the setting is read from is ready
        AppAppearance.apply(this)

        setContent {

            // the sdk's Pro, the server's once a balance loads; the stored jwt's
            // claim stays Free after a purchase (support inbox 8259)
            val isPro by jwtManager.isPro.collectAsState()

            URNetworkTheme {
                MainNavHost(
                    earningsViewModel,
                    settingsViewModel,
                    planViewModel,
                    subscriptionBalanceViewModel,
                    overlayViewModel,
                    animateIn,
                    link,
                    activityResultSender,
                    bundleStore,
                    isPro = isPro
                )
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    settingsViewModel.requestPermission.collect { shouldRequest ->
                        requestNotificationPermissionIfNeeded(shouldRequest)
                    }
                }
                launch {
                    planViewModel.requestPlanUpgrade.collect { shouldRequest ->
                        if (shouldRequest) {
                            planViewModel.resetPlanUpgradeRequest()
                            handlePlanUpgradeRequest(app)
                        }
                    }
                }
            }
        }

        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onPause(owner: LifecycleOwner) {
                Log.i("Lifecycle", "Activity onPause")
                subscriptionBalanceViewModel.stopBackgroundPolling()
            }
            override fun onResume(owner: LifecycleOwner) {
                Log.i("Lifecycle", "Activity onResume")
                subscriptionBalanceViewModel.setErrorReachingSubscriptionBalance(false)
                subscriptionBalanceViewModel.createBackgroundPollingJob()
            }
        })

        // the screen started before the state was ready: its start's work now
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            startWithApplicationState(app)
        }
    }

    override fun onStart() {
        super.onStart()

        // before the application state is ready, the creation does the
        // start's work once it is (createWithApplicationState)
        if (createdWithApplicationState) {
            startWithApplicationState(application as MainApplication)
        }
    }

    /** The start's work, once the application state is ready. */
    private fun startWithApplicationState(app: MainApplication) {
        // signed out while this screen was away, when the system dropped or
        // refused the sign-out's own start of the sign-in screen
        // (SignInScreen): the sign-in screen now
        if (app.leaveMainScreenIfSignedOut(this)) {
            return
        }

        // do this once at start
        lifecycleScope.launch {
            if (app.vpnRequestStart) {
                requestPermissionsThenStartVpnServiceWithRestart()
            }
        }

        app.vpnRequestStartListener = {
            lifecycleScope.launch {
                if (app.vpnRequestStart) {
                    requestPermissionsThenStartVpnServiceWithRestart()
                }
            }
        }

        settingsViewModel.checkPermissionStatus(this)
        confirmUpgrade(intent)
    }

    /** What a link hands over in [intent], once: this screen's own, or another's while it is open (OpenMainScreens). */
    private fun takeLink(intent: Intent) {
        MainLink.from(intent)?.let { link = it }

        // the ur.io bridge signed a wallet-connect challenge for the earnings screen
        // (forwarded by the login activity, which receives the ur:// redirect)
        intent.getStringExtra(SnWalletConnectExtras.ADDRESS)?.let { address ->
            val signature = intent.getStringExtra(SnWalletConnectExtras.SIGNATURE) ?: ""
            val message = intent.getStringExtra(SnWalletConnectExtras.MESSAGE) ?: ""
            intent.removeExtra(SnWalletConnectExtras.ADDRESS)
            earningsViewModel.onWalletSigned(address, signature, message)
        }
        intent.getStringExtra(SnWalletConnectExtras.ERROR)?.let { error ->
            intent.removeExtra(SnWalletConnectExtras.ERROR)
            earningsViewModel.onWalletSignFailed(error)
        }
    }

    private fun confirmUpgrade(intent: Intent) {
        if (intent.getBooleanExtra("UPGRADE_SUBSCRIPTION_SUCCESS", false)) {
            intent.removeExtra("UPGRADE_SUBSCRIPTION_SUCCESS")
            // a checkout returned through the login deep link: the overlay follows the
            // server's confirmation (MainNavHost purchaseConfirmedSequence)
            subscriptionBalanceViewModel.confirmPurchase()
        }
    }

    override fun onResume() {
        super.onResume()
    }

    override fun onStop() {
        super.onStop()

        val app = application as MainApplication

        app.vpnRequestStartListener = null
    }

    override fun onDestroy() {
        // a finished screen gets no answer to a request it showed: the next
        // start may show it again (a recreation keeps its launcher's answer)
        if (isFinishing) {
            (application as MainApplication).vpnConsentLaunch.answered()
        }
        super.onDestroy()
    }

    private fun requestNotificationPermissionIfNeeded(shouldRequest: Boolean) {
        if (!shouldRequest) {
            return
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            settingsViewModel.onPermissionResult(true)
            settingsViewModel.resetPermissionRequest()
            return
        }

        if (ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            settingsViewModel.onPermissionResult(true)
            settingsViewModel.resetPermissionRequest()
        } else {
            requestPermissionLauncher?.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun handlePlanUpgradeRequest(app: MainApplication) {
        Log.i(TAG, "requestPlanUpgrade triggered")

        // Play is told which network buys, so nothing opens without one; the
        // same tap goes on once the network space is up
        val notReady = {
            planViewModel.endPurchase { it.fail("network_not_found", "") }
            planViewModel.setChangePlanError(getString(R.string.account_isn_t_ready_for_purchases))
            planViewModel.setInProgress(false)
        }

        planViewModel.viewModelScope.launch {
            val localState = awaitPurchaseAccount {
                app.networkSpaceManagerProvider.getNetworkSpace()?.asyncLocalState
            }
            if (localState == null) {
                Log.i(TAG, "no network space or local state")
                notReady()
                return@launch
            }

            localState.parseByJwt { jwt, success ->
                val networkId = if (success) jwt?.networkId else null
                if (networkId == null) {
                    Log.i(TAG, "jwt network id is null")
                    notReady()
                } else {
                    Log.i(TAG, "jwt network id read")
                    lifecycleScope.launch {
                        upgradePlan(networkId.toString())
                    }
                }
            }
        }
    }

    private suspend fun upgradePlan(networkId: String) {

        Log.i("MainActivity", "upgrade plan hit")

        val app = application as MainApplication

        val billingClient = planViewModel.billingClient.value

        val activity = this

        val params = QueryProductDetailsParams.newBuilder()

        val productList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId("supporter")
                .setProductType(BillingClient.ProductType.SUBS)
                .build(),
        )

        params.setProductList(productList)

        val productDetailsResult: ProductDetailsResult? = withContext(Dispatchers.IO) {
            billingClient?.queryProductDetails(params.build())
        }

        // Process the result.

        // An activity reference from which the billing flow will be launched.
        // val activity : Activity = ...;

        // FIXME find the product details that correspond to the selected plan

        val productDetails = productDetailsResult?.productDetailsList?.find { productDetails: ProductDetails ->
            productDetails.productId == "supporter"
        }

        Log.i("MainActivity", "FOUND PRODUCT DETAILS $productDetails")

        if (productDetails == null) {

            planViewModel.endPurchase { it.fail("product_not_found", "") }
            planViewModel.setChangePlanError(getString(playPurchaseErrorLine(BillingClient.BillingResponseCode.ITEM_UNAVAILABLE, sheetOpened = false)))
            planViewModel.setInProgress(false)

            return
        }

        // the offer for the plan the user picked (yearly by default)
        val offer = offerForPlan(productDetails.subscriptionOfferDetails ?: emptyList(), planViewModel.selectedPlan, planViewModel.preferredOfferTag)

        if (offer == null) {

            planViewModel.endPurchase { it.fail("offer_not_found", "") }
            planViewModel.setChangePlanError(getString(playPurchaseErrorLine(BillingClient.BillingResponseCode.ITEM_UNAVAILABLE, sheetOpened = false)))
            planViewModel.setInProgress(false)

            return
        }

        val productDetailsParamsList = listOf(
            BillingFlowParams.ProductDetailsParams.newBuilder()
                // retrieve a value for "productDetails" by calling queryProductDetailsAsync()
                .setProductDetails(productDetails)
                // to get an offer token, call ProductDetails.subscriptionOfferDetails()
                // for a list of offers that are available to the user
                .setOfferToken(offer.offerToken)
                .build()
        )

//        val subscriptionCreatePaymentIdResult: SubscriptionCreatePaymentIdResult? = withContext(
//            Dispatchers.IO) {
//            app.api?.subscriptionCreatePaymentId(SubscriptionCreatePaymentIdArgs())
//        }

        val buildingFlowParamsBuilder = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(productDetailsParamsList)

        buildingFlowParamsBuilder.setObfuscatedAccountId(networkId)

        // Change to yearly (BuyProOffer.kt): the yearly plan takes the place of
        // this network's monthly one. The year is paid now, and Play adds what is
        // left of the month to it
        val changeToYearly = planViewModel.selectedPlan == PlanType.YEARLY &&
            subscriptionBalanceViewModel.buyPro.value?.kind == Sdk.BuyProKindChangeToYearly
        if (changeToYearly) {
            val owned = withContext(Dispatchers.IO) {
                billingClient?.queryPurchasesAsync(
                    QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
                )
            }?.purchasesList.orEmpty().map { purchase ->
                PlayOwnedPlan(
                    purchaseToken = purchase.purchaseToken,
                    products = purchase.products,
                    purchased = purchase.purchaseState == Purchase.PurchaseState.PURCHASED,
                    autoRenewing = purchase.isAutoRenewing,
                    networkId = purchase.accountIdentifiers?.obfuscatedAccountId,
                )
            }
            playPlanToReplace(owned, productDetails.productId, networkId, changeToYearly)?.let { oldPurchaseToken ->
                buildingFlowParamsBuilder.setSubscriptionUpdateParams(
                    BillingFlowParams.SubscriptionUpdateParams.newBuilder()
                        .setOldPurchaseToken(oldPurchaseToken)
                        .setSubscriptionReplacementMode(
                            BillingFlowParams.SubscriptionUpdateParams.ReplacementMode.CHARGE_FULL_PRICE
                        )
                        .build()
                )
            }
        }

        val billingFlowParams = buildingFlowParamsBuilder.build()

        // Play takes the money before the server sees the purchase, and the server
        // cannot refuse it (support inbox 7334). A guest pays first and adds a
        // sign-in right after (GuestPaidSignInAlert), once its server takes a
        // guest's payment; until it says so, a network known to be a guest adds
        // the sign-in first, and one not known yet to be one right after paying
        // (GuestAccount.asksForSignIn). Every launch passes here, a purchase or
        // Try again.
        if (GuestAccount.upgradeEntry(
                isGuest = subscriptionBalanceViewModel.isGuestNetwork.value,
                guestCanPay = subscriptionBalanceViewModel.guestCanPay.value,
            ) == UpgradeEntry.AddSignInMethod
        ) {
            planViewModel.endPurchase { it.fail(GuestAccount.PURCHASE_ERROR_GUEST_SIGN_IN_REQUIRED, "") }
            planViewModel.setInProgress(false)
            // the add-sign-in sheet, as a refused card purchase opens it
            subscriptionBalanceViewModel.guestSignInRequired()
            return
        }

        // A Team has a plan of its own in place of Pro. Asked last, with nothing
        // that waits before the sheet: Play takes the money first, and every
        // launch passes here too, wherever its tap came from.
        when (subscriptionBalanceViewModel.canBuyPro()) {
            true -> Unit
            false -> {
                planViewModel.endPurchase { it.fail("team_has_own_plan", "") }
                planViewModel.setInProgress(false)
                subscriptionBalanceViewModel.openTeamPlan()
                return
            }
            // nobody is signed in now, so no one can say: the same tap goes on once they are
            null -> {
                planViewModel.endPurchase { it.fail("network_not_found", "") }
                planViewModel.setChangePlanError(getString(R.string.account_isn_t_ready_for_purchases))
                planViewModel.setInProgress(false)
                return
            }
        }

        activity.let { a ->
            val billingResult = billingClient?.launchBillingFlow(a, billingFlowParams)
            Log.i("MainActivity", "billing result: $billingResult")
            if (billingResult == null || billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
                planViewModel.setChangePlanError(getString(playPurchaseErrorLine(billingResult?.responseCode, sheetOpened = false)))
                planViewModel.endPurchase { it.fail("play_launch_${billingResult?.responseCode}", "") }
                planViewModel.setInProgress(false)
            } else {
                planViewModel.playSheetOpened()
            }
        }

    }
}
