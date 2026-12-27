package com.bringyour.network.ui.account

import com.bringyour.network.ui.components.rememberFoldSafeSheetState
import com.bringyour.network.ui.components.tabletReadableColumn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowOutward
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.bringyour.network.R
import com.bringyour.network.ShownPlan
import com.bringyour.network.ui.components.SectionLoadError
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.navigateToUpgrade
import com.bringyour.network.ui.components.URNavListItem
import com.bringyour.network.ui.components.HelpTopic
import com.bringyour.network.ui.components.AccountSwitcher
import com.bringyour.network.ui.components.LoginMode
import com.bringyour.network.ui.components.PlanAccountNameLine
import com.bringyour.network.ui.components.UsageBar
import com.bringyour.network.ui.components.dataInfoShowsFreeRefresh
import com.bringyour.network.ui.components.overlays.OverlayMode
import com.bringyour.network.ui.components.redeemTransferBalanceCode.RedeemTransferBalanceCodeSheet
import com.bringyour.network.ui.shared.viewmodels.OverlayViewModel
import com.bringyour.network.ui.shared.viewmodels.Plan
import com.bringyour.network.ui.shared.viewmodels.PlanViewModel
import com.bringyour.network.ui.shared.viewmodels.PostQuantumIdentityViewModel
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.network.ui.theme.FaintMark
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.wallet.EarningsFormat
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.upgrade.AccountPaymentNotices
import com.bringyour.network.ui.upgrade.BuyProSnapshot
import com.bringyour.network.ui.upgrade.rememberBuyProAction
import com.bringyour.network.ui.upgrade.GiftPlanNotice
import com.bringyour.network.ui.upgrade.OtherPlanNotice
import com.bringyour.network.ui.upgrade.PaymentPastDueNotice
import com.bringyour.network.ui.account.beta.AccountBetaRow
import com.bringyour.network.ui.account.name.NameNoticeBanner
import com.bringyour.network.ui.account.name.NameNoticeUi
import com.bringyour.network.ui.account.team.AccountTeamCard
import com.bringyour.network.ui.upgrade.TrialStatusLine
import com.bringyour.network.utils.formatDecimalString
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    navController: NavHostController,
    accountViewModel: AccountViewModel,
    overlayViewModel: OverlayViewModel,
    planViewModel: PlanViewModel,
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    totalAccountPoints: Double,
    accountPointsLoaded: Boolean,
    totalReferrals: Long,
    accountPointsFailed: Boolean = false,
    retryAccountPoints: () -> Unit = {},
    meanReliabilityWeight: Double,
    isPro: Boolean,
    // where a row of the account list goes; beside a detail pane (medium width
    // and up) it replaces the chosen screen instead of stacking on it
    navigate: (Route) -> Unit = { navController.navigate(it) },
    // the screen open beside the list, highlighted in it; null with no detail pane
    chosenRoute: Route? = null,
    // kept by the caller, so moving between the list pane and the full screen
    // on a resize keeps the scroll and an open redeem sheet
    scrollState: ScrollState = rememberScrollState(),
    isPresentingRedeemTransferBalanceSheet: Boolean,
    setPresentingRedeemTransferBalanceSheet: (Boolean) -> Unit,
    // the five-tab shell's rows at the top of the list (A1); null while the
    // sidecar gate is closed
    sidecarRows: AccountSidecarRowsState? = null,
    // Account › Beta's row: the Play testing build while the Burner and Bot
    // beta is offered (ui/account/beta); never in a production build (Q15)
    betaRow: Boolean = false,
    // somebody's claim on the network's name, null for none
    nameNotice: NameNoticeUi? = null,
    postQuantumIdentityViewModel: PostQuantumIdentityViewModel = hiltViewModel(),
    teamIdentity: @Composable (String) -> Unit = { AccountTeamCard(planAccountName = it) },
) {

    val scope = rememberCoroutineScope()

    val networkUser by accountViewModel.networkUser.collectAsState()
    val currentStore by subscriptionBalanceViewModel.currentStore.collectAsState()
    val priceTier by subscriptionBalanceViewModel.priceTier.collectAsState()
    val onboardingOffer by subscriptionBalanceViewModel.onboardingOffer.collectAsState()
    // the welcome offer as the Get Pro screen sells it: the store's prices (on
    // Play, Play's own first-year price, only once Play lists the tagged offer).
    // Built from the tier alone it printed "$30.00" beside Get Pro's "$29.99"
    val accountOffer = com.bringyour.network.ui.upgrade.rememberPlanPresentation(planViewModel, priceTier, onboardingOffer).offer
    // the win-back offer as the Get Pro screen sells it (on Play, only once
    // Play lists the tagged offer)
    val winbackOffer by subscriptionBalanceViewModel.winbackOffer.collectAsState()
    val accountWinback = com.bringyour.network.ui.upgrade.rememberPlanPresentation(planViewModel, priceTier, null, winbackOffer).winback
    val availableBalanceByteCount by subscriptionBalanceViewModel.availableBalanceByteCount.collectAsState()
    val dailyBalanceBytes by subscriptionBalanceViewModel.startBalanceByteCount.collectAsState()
    // the sdk's plan: never Free before the server answered (support inbox 4074)
    val shownPlan by subscriptionBalanceViewModel.shownPlan.collectAsState()
    // the account the plan is on, by the name the account switcher shows; none for a guest
    val planAccountNetworkName = networkUser?.networkName ?: ""
    val planAccountGuest = accountViewModel.loginMode == LoginMode.Guest
    val planAccountName = remember(planAccountNetworkName, planAccountGuest) {
        Sdk.planAccountName(planAccountNetworkName, planAccountGuest)
    }

    // the button that sells Pro beside the plan: the sdk's (BuyProOffer.kt). A
    // guest the server takes no payment from yet has Create an account alone
    val buyPro by subscriptionBalanceViewModel.buyPro.collectAsState()
    val guestCanPay by subscriptionBalanceViewModel.guestCanPay.collectAsState()
    val openBuyPro = rememberBuyProAction(
        planViewModel = planViewModel,
        subscriptionBalanceViewModel = subscriptionBalanceViewModel,
        openUpgrade = { navController.navigateToUpgrade(Sdk.PaywallEntryPointGetPro) },
        openChangeToYearly = { navController.navigate(Route.ChangeToYearly) },
    )

    val refreshState = rememberPullToRefreshState()

    val redeemTransferBalanceSheetState = rememberFoldSafeSheetState()

    LaunchedEffect(Unit) {
        subscriptionBalanceViewModel.fetchSubscriptionBalance()
        // the plan area shows the trial: its details are read again
        // (SubscriptionStateTracker.Refresh)
        subscriptionBalanceViewModel.refreshSubscriptionState()
    }

    Scaffold() { innerPadding ->

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            PullToRefreshBox(
                isRefreshing = subscriptionBalanceViewModel.isRefreshingSubscriptionBalance,
                state = refreshState,
                onRefresh = subscriptionBalanceViewModel.refreshSubscriptionBalance,
            ) {

                Column(
                    modifier = Modifier
                        .tabletReadableColumn()
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .background(PageBackground)
                        // .padding(16.dp),
                ) {

                    AccountScreenContent(
                        loginMode = accountViewModel.loginMode,
                        navController = navController,
                        navigate = navigate,
                        chosenRoute = chosenRoute,
                        scope = scope,
                        networkName = networkUser?.networkName,
                        planAccountName = planAccountName,
                        teamCard = {
                            if (sidecarRows != null) teamIdentity(planAccountName)
                        },
                        totalAccountPoints = totalAccountPoints,
                        accountPointsLoaded = accountPointsLoaded,
                        accountPointsFailed = accountPointsFailed,
                        retryAccountPoints = retryAccountPoints,
                        currentPlan = if (isPro) Plan.Supporter else Plan.Basic,
                        currentStore = currentStore,
                        accountOffer = accountOffer,
                        accountWinback = accountWinback,
                        launchOverlay = overlayViewModel.launch,
                        onPlanLabelTap = { overlayViewModel.launchSunglassesFlight() },
                        shownPlan = shownPlan,
                        retryPlan = subscriptionBalanceViewModel.refreshSubscriptionBalance,
                        buyPro = buyPro?.takeIf { accountViewModel.loginMode != LoginMode.Guest || guestCanPay },
                        onBuyPro = { buyPro?.let { openBuyPro(it) } },
                        isProcessingUpgrade = subscriptionBalanceViewModel.isPollingSubscriptionBalance,
                        isCheckingSolanaTransaction = subscriptionBalanceViewModel.isCheckingSolanaTransaction.collectAsState().value,
                        isPollingSubscriptionBalance = subscriptionBalanceViewModel.isPolling,
                        usedBytes = subscriptionBalanceViewModel.usedBalanceByteCount,
                        pendingBytes = subscriptionBalanceViewModel.pendingBalanceByteCount,
                        availableBytes = availableBalanceByteCount,
                        totalReferrals = totalReferrals,
                        meanReliabilityWeight = meanReliabilityWeight,
                        dailyBalanceBytes = dailyBalanceBytes,
                        launchRedeemTransferBalanceCodeSheet = {
                            setPresentingRedeemTransferBalanceSheet(true)
                        },
                        sidecarRows = sidecarRows,
                        betaRow = betaRow,
                        nameNotice = nameNotice,
                        postQuantumIdentityViewModel = postQuantumIdentityViewModel,
                        // a payment that did not go through, another plan beside a crypto
                        // payment and the free trial's status (every flavor), then a
                        // crypto payment in progress, a one-time term (src/cryptoPay;
                        // nothing on Play), then a gift's year of Pro, which does not
                        // renew (every flavor)
                        planNotices = {
                            PaymentPastDueNotice(
                                subscriptionBalanceViewModel = subscriptionBalanceViewModel,
                                openUpgrade = { navController.navigateToUpgrade(Sdk.PaywallEntryPointPaymentFailed) },
                            )
                            OtherPlanNotice(subscriptionBalanceViewModel = subscriptionBalanceViewModel)
                            TrialStatusLine(subscriptionBalanceViewModel = subscriptionBalanceViewModel)
                            AccountPaymentNotices(
                                subscriptionBalanceViewModel = subscriptionBalanceViewModel,
                                openUpgrade = { navController.navigateToUpgrade(Sdk.PaywallEntryPointGetPro) },
                            )
                            GiftPlanNotice(subscriptionBalanceViewModel = subscriptionBalanceViewModel)
                        },
                    )
                }
            }
        }

        if (isPresentingRedeemTransferBalanceSheet) {
            RedeemTransferBalanceCodeSheet(
                sheetState = redeemTransferBalanceSheetState,
                setIsPresenting = setPresentingRedeemTransferBalanceSheet,
                onSuccess = {
                    // the sheet confirmed what the code added: data, or a gift
                    // code's year of Pro. The redeem is committed when the server
                    // answers, so one balance read shows either, Pro included (it
                    // refreshes the token when Pro changes). The purchase overlay
                    // and its confirmation poll are for payments.
                    subscriptionBalanceViewModel.fetchSubscriptionBalance()
                }
            )
        }

    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreenContent(
    loginMode: LoginMode,
    navController: NavHostController,
    scope: CoroutineScope,
    // where the account list's rows go (AccountScreen)
    navigate: (Route) -> Unit = { navController.navigate(it) },
    // the screen open beside the list, highlighted in it
    chosenRoute: Route? = null,
    networkName: String?,
    // the account the plan is on (Sdk.planAccountName), under the plan; empty shows none
    planAccountName: String = "",
    totalAccountPoints: Double,
    accountPointsLoaded: Boolean,
    currentPlan: Plan,
    accountPointsFailed: Boolean = false,
    retryAccountPoints: () -> Unit = {},
    currentStore: String?,
    // the welcome offer while it can be redeemed (read-only on this screen)
    accountOffer: com.bringyour.network.ui.upgrade.OfferPresentation? = null,
    // a returning subscriber's win-back offer while this app can sell it (read-only here)
    accountWinback: com.bringyour.network.ui.upgrade.WinbackPresentation? = null,
    launchOverlay: (OverlayMode) -> Unit,
    // a Pro network's plan label replays the Pro celebration
    onPlanLabelTap: () -> Unit = {},
    // the sdk's plan (support inbox 4074): Loading or Unreachable until the
    // server answers, never Free; retryPlan reads the balance again
    shownPlan: ShownPlan = if (currentPlan == Plan.Supporter) ShownPlan.Pro else ShownPlan.Free,
    retryPlan: () -> Unit = {},
    // the button that sells Pro beside the plan (BuyProOffer.kt); null for none
    buyPro: BuyProSnapshot? = null,
    onBuyPro: () -> Unit = {},
    isProcessingUpgrade: Boolean, // checking for Stripe, Apple, Play
    isCheckingSolanaTransaction: Boolean, // checking for potential Solana transaction
    isPollingSubscriptionBalance: Boolean,
    usedBytes: Long,
    availableBytes: Long,
    pendingBytes: Long,
    totalReferrals: Long,
    meanReliabilityWeight: Double,
    dailyBalanceBytes: Long,
    launchRedeemTransferBalanceCodeSheet: () -> Unit,
    // the five-tab shell's rows at the top of the list (A1): Leaderboard,
    // moved in from the tab bar, and the areas the shell adds; null while
    // the sidecar gate is closed
    sidecarRows: AccountSidecarRowsState? = null,
    // Account › Beta's row (AccountScreen)
    betaRow: Boolean = false,
    // the notice above the first row (AccountScreen)
    nameNotice: NameNoticeUi? = null,
    // null in previews, rendering the panel's empty (no key) state
    postQuantumIdentityViewModel: PostQuantumIdentityViewModel? = null,
    // the flavor's lines under the plan (AccountPaymentNotices)
    planNotices: @Composable () -> Unit = {},
    teamCard: @Composable () -> Unit = {},
) {

    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBackground)
            .padding(vertical = 16.dp),
        verticalArrangement = Arrangement.Top
    ) {

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(id = R.string.account), style = MaterialTheme.typography.headlineSmall)
            AccountSwitcher(
                loginMode = loginMode,
                networkName = networkName,
                // Pro members get a glowing gold ring around their avatar
                isPro = currentPlan == Plan.Supporter,
                openReferrals = { navController.navigate(Route.Referrals) },
                createAccount = { navController.navigate(Route.GuestConversion) }
            )
        }

        Spacer(modifier = Modifier.height(28.dp))

        Box(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .background(
                    MainTintedBackgroundBase,
                    RoundedCornerShape(12.dp)
                )
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column() {

                AccountRootSubscription(
                    loginMode = loginMode,
                    currentPlan = currentPlan,
                    onPlanLabelTap = onPlanLabelTap,
                    shownPlan = shownPlan,
                    retryPlan = retryPlan,
                    buyPro = buyPro,
                    onBuyPro = onBuyPro,
                    currentStore = currentStore,
//                    scope = scope,
                    // never logs out: that stranded a guest's plan and balance on
                    // a network with no login to come back to (GuestAccount)
                    createAccount = { navController.navigate(Route.GuestConversion) },
                    isProcessingUpgrade = isProcessingUpgrade,
                    isPollingSubscriptionBalance = isPollingSubscriptionBalance,
                    isCheckingSolanaTransaction = isCheckingSolanaTransaction,
                    navController = navController
                )

                // which account the plan is on, under every flavor's plan row
                PlanAccountNameLine(name = planAccountName)
                teamCard()

                planNotices()

                if (shownPlan.sellsPro && accountOffer != null) {
                    AccountOfferLine(
                        offer = accountOffer,
                        openGetPro = { navController.navigateToUpgrade(Sdk.PaywallEntryPointGetPro) }
                    )
                } else if (shownPlan.sellsPro && accountWinback != null) {
                    AccountWinbackLine(
                        winback = accountWinback,
                        openGetPro = { navController.navigateToUpgrade(Sdk.PaywallEntryPointGetPro) }
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                UsageBar(
                    usedBytes = usedBytes,
                    pendingBytes = pendingBytes,
                    availableBytes = availableBytes,
                    totalReferrals = totalReferrals,
                    meanReliabilityWeight = meanReliabilityWeight,
                    dailyByteCount = dailyBalanceBytes,
                    onReferralClick = {
                        if (loginMode == LoginMode.Authenticated) {
                            navController.navigate(Route.Referrals)
                        } else {
                            navController.navigate(Route.GuestConversion)
                        }
                    },
                    // the free plan's refresh, once the server said Free
                    showFreeRefresh = shownPlan == ShownPlan.Free && dataInfoShowsFreeRefresh(currentPlan),
                    // the plan row shows its own Try again for a failed read,
                    // except a guest's, which reads Guest
                    retryFigures = retryPlan.takeIf {
                        loginMode == LoginMode.Guest || shownPlan != ShownPlan.Unreachable
                    },
                )

                /**
                 * "Redeem balance code" gets its own row, as a full-width touch target.
                 *
                 * It used to be a small right-aligned text link tucked under the usage
                 * bar, sharing space with the referral affordance -- a fiddly thing to
                 * hit on a phone, and easy to miss entirely. The whole row is now
                 * tappable, with a chevron so it reads as somewhere to go.
                 */
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { launchRedeemTransferBalanceCodeSheet() }
                        .padding(vertical = 14.dp, horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(id = R.string.redeem_balance_code),
                        style = MaterialTheme.typography.bodyLarge,
                        color = BlueMedium
                    )

                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = BlueMedium
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                HorizontalDivider()

                Spacer(modifier = Modifier.height(16.dp))

                // earnings area: points first; the Earnings screen has the protocol layer
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (loginMode == LoginMode.Guest) {
                                navigate(Route.GuestConversion)
                            } else {
                                navigate(Route.Earnings)
                            }
                        }
                ) {
                    Column {
                        Text(
                            stringResource(id = R.string.earnings),
                            style = TextStyle(
                                color = TextMuted
                            )
                        )
                        if (accountPointsFailed) {
                            // a failed fetch is an error, not "0 points"
                            SectionLoadError(
                                onRetry = retryAccountPoints,
                                modifier = Modifier.heightIn(min = 42.dp),
                            )
                        } else if (accountPointsLoaded) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 42.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                ) {
                                    Text(
                                        EarningsFormat.points(totalAccountPoints),
                                        style = MaterialTheme.typography.headlineMedium
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        stringResource(id = R.string.points_earned),
                                        modifier = Modifier.offset(y = -8.dp),
                                        style = TextStyle(
                                            color = TextMuted
                                        )
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = BlueMedium,
                                    modifier = Modifier.offset(y = (-8).dp)
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.heightIn(min = 42.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .width(16.dp)
                                        .height(16.dp),
                                    color = TextMuted,
                                    trackColor = FaintMark,
                                    strokeWidth = 2.dp
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (nameNotice != null) {
            NameNoticeBanner(nameNotice, Modifier.padding(horizontal = 16.dp)) { navigate(Route.NetworkName) }
            Spacer(modifier = Modifier.height(16.dp))
        }

        if (sidecarRows != null) {
            AccountSidecarRows(
                rows = sidecarRows,
                guest = loginMode != LoginMode.Authenticated,
                navigate = navigate,
                chosenRoute = chosenRoute,
            )
        }

        // with the five tabs the sdk's list above has these too
        if (sidecarRows == null || sidecarRows.preview) {
            if (betaRow) {
                AccountBetaRow(navigate = navigate, selected = chosenRoute == Route.Beta)
            }

            URNavListItem(
                iconResourceId = R.drawable.nav_list_item_user,
                text = stringResource(id = R.string.profile),
                onClick = {
                    if (loginMode == LoginMode.Authenticated) {
                        navigate(Route.Profile)
                    } else {
                        navigate(Route.GuestConversion)
                    }
                },
                selected = chosenRoute == Route.Profile
            )
            HorizontalDivider()
            // the account's sign-ins, with sign out; always listed, and the
            // screen says when the server has no session list yet. A guest
            // network has no sign-in method to come back with, so it adds one
            // first, like Profile
            URNavListItem(
                iconResourceId = R.drawable.nav_list_item_sessions,
                text = stringResource(id = R.string.sessions_title),
                onClick = {
                    if (loginMode == LoginMode.Authenticated) {
                        navigate(Route.Sessions)
                    } else {
                        navigate(Route.GuestConversion)
                    }
                },
                selected = chosenRoute == Route.Sessions
            )
            HorizontalDivider()
            // the network's API keys, with create and delete, beside Sessions,
            // the other credentials. A key gives full access to the network, so
            // a guest network adds a sign-in method first, like Sessions
            URNavListItem(
                iconResourceId = R.drawable.nav_list_item_api_keys,
                text = stringResource(id = R.string.api_keys_title),
                onClick = {
                    if (loginMode == LoginMode.Authenticated) {
                        navigate(Route.ApiKeys)
                    } else {
                        navigate(Route.GuestConversion)
                    }
                },
                selected = chosenRoute == Route.ApiKeys
            )
            HorizontalDivider()
            URNavListItem(
                iconResourceId = R.drawable.nav_list_item_settings,
                text = stringResource(id = R.string.settings),
                onClick = {
                    if (loginMode == LoginMode.Authenticated) {
                        navigate(Route.Settings)
                    } else {
                        navigate(Route.GuestConversion)
                    }
                },
                selected = chosenRoute == Route.Settings
            )
            HorizontalDivider()
            URNavListItem(
                iconResourceId = R.drawable.nav_list_item_wallet,
                text = stringResource(id = R.string.earnings),
                onClick = {
                    if (loginMode == LoginMode.Authenticated) {
                        navigate(Route.Earnings)
                    } else {
                        navigate(Route.GuestConversion)
                    }
                },
                selected = chosenRoute == Route.Earnings
            )
            HorizontalDivider()
            URNavListItem(
                iconResourceId = R.drawable.nav_list_item_refer,
                text = stringResource(id = R.string.referrals),
                onClick = {
                    if (loginMode == LoginMode.Authenticated) {
                        navigate(Route.Referrals)
                    } else {
                        navigate(Route.GuestConversion)
                    }
                },
                selected = chosenRoute == Route.Referrals
            )
            HorizontalDivider()
            // the quick connect tile and the home screen widgets need no account,
            // so the row is open to guests too
            URNavListItem(
                iconResourceId = R.drawable.nav_list_item_widgets,
                text = stringResource(id = R.string.widgets),
                onClick = {
                    navigate(Route.Widgets)
                },
                selected = chosenRoute == Route.Widgets
            )
            HorizontalDivider()
            // the extender settings of this network space, and the share and
            // import of an extender list (EXTENDER.md K6, K7)
            URNavListItem(
                iconResourceId = R.drawable.nav_list_item_extenders,
                text = stringResource(id = R.string.extenders),
                onClick = {
                    if (loginMode == LoginMode.Authenticated) {
                        navigate(Route.Extenders)
                    } else {
                        navigate(Route.GuestConversion)
                    }
                },
                selected = chosenRoute == Route.Extenders,
                helpTopic = HelpTopic.Extender,
            )
            HorizontalDivider()

            /**
             * view IP
             */
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clickable {
                        uriHandler.openUri("https://ur.io/ip")
                    }
                    .padding(vertical = 12.dp, horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row {
                    Icon(
                        Icons.Filled.LocationOn,
                        contentDescription = null,
                        tint = TextMuted
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(stringResource(id = R.string.check_ip))
                }
                Row {
                    Icon(
                        Icons.Filled.ArrowOutward,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier
                            .size(18.dp)
                    )

                    Spacer(modifier = Modifier.width(4.dp))
                }
            }
            HorizontalDivider()
        }

        Spacer(modifier = Modifier.height(16.dp))

        /**
         * Post Quantum Identity
         */
        PostQuantumIdentityPanel(
            viewModel = postQuantumIdentityViewModel,
            navigateToProviderIdentities = {
                navigate(Route.ProviderIdentities)
            }
        )

        Spacer(modifier = Modifier.height(16.dp))

    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview
@Composable
private fun AccountSupporterAuthenticatedPreview() {

    val navController = rememberNavController()

    val scope = rememberCoroutineScope()

    URNetworkTheme {

        Scaffold() { innerPadding ->
            Column(
                modifier = Modifier
                    .padding(innerPadding)
                    .padding(16.dp)
            ) {

                AccountScreenContent(
                    loginMode = LoginMode.Authenticated,
                    navController = navController,
                    scope = scope,
                    networkName = "ur_network",
                    totalAccountPoints = 120.12387,
                    accountPointsLoaded = true,
                    currentPlan = Plan.Supporter,
                    launchOverlay = {},
                    isProcessingUpgrade = false,
                    usedBytes = 30_000,
                    pendingBytes = 10_000,
                    availableBytes = 60_000,
                    isCheckingSolanaTransaction = false,
                    isPollingSubscriptionBalance = false,
                    currentStore = null,
                    totalReferrals = 1,
                    meanReliabilityWeight = 0.1,
                    launchRedeemTransferBalanceCodeSheet = {},
                    dailyBalanceBytes = 10_000
                )
            }
        }

    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview
@Composable
private fun AccountBasicAuthenticatedPreview() {

    val navController = rememberNavController()

    val scope = rememberCoroutineScope()

    URNetworkTheme {

        Scaffold() { innerPadding ->
            Column(
                modifier = Modifier
                    .padding(innerPadding)
                    .padding(16.dp)
            ) {

                AccountScreenContent(
                    loginMode = LoginMode.Authenticated,
                    navController = navController,
                    scope = scope,
                    networkName = "ur_network",
                    totalAccountPoints = 120.12387,
                    accountPointsLoaded = true,
                    currentPlan = Plan.Basic,
                    launchOverlay = {},
                    isProcessingUpgrade = false,
                    usedBytes = 30_000,
                    pendingBytes = 10_000,
                    availableBytes = 60_000,
                    isCheckingSolanaTransaction = false,
                    isPollingSubscriptionBalance = false,
                    currentStore = null,
                    totalReferrals = 1,
                    meanReliabilityWeight = 0.1,
                    launchRedeemTransferBalanceCodeSheet = {},
                    dailyBalanceBytes = 10_000
                )
            }
        }

    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview
@Composable
private fun AccountGuestPreview() {

    val navController = rememberNavController()

    val scope = rememberCoroutineScope()

    URNetworkTheme {
        Scaffold() { innerPadding ->
            Column(
                modifier = Modifier
                    .padding(innerPadding)
                    .padding(16.dp)
            ) {

                AccountScreenContent(
                    loginMode = LoginMode.Guest,
                    navController = navController,
                    scope = scope,
                    networkName = "ur_network",
                    totalAccountPoints = 0.0,
                    accountPointsLoaded = true,
                    currentPlan = Plan.Basic,
                    launchOverlay = {},
                    isProcessingUpgrade = false,
                    usedBytes = 30_000,
                    pendingBytes = 10_000,
                    availableBytes = 60_000,
                    isCheckingSolanaTransaction = false,
                    isPollingSubscriptionBalance = false,
                    currentStore = null,
                    totalReferrals = 1,
                    meanReliabilityWeight = 0.1,
                    launchRedeemTransferBalanceCodeSheet = {},
                    dailyBalanceBytes = 10_000
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview
@Composable
private fun AccountGuestNoWalletPreview() {

    val navController = rememberNavController()

    val scope = rememberCoroutineScope()

    URNetworkTheme {

        Scaffold() { innerPadding ->
            Column(
                modifier = Modifier
                    .padding(innerPadding)
                    .padding(16.dp)
            ) {
                AccountScreenContent(
                    loginMode = LoginMode.Guest,
                    navController = navController,
                    scope = scope,
                    networkName = "ur_network",
                    totalAccountPoints = 0.0,
                    accountPointsLoaded = false,
                    currentPlan = Plan.Basic,
                    launchOverlay = {},
                    isProcessingUpgrade = false,
                    usedBytes = 30_000,
                    pendingBytes = 10_000,
                    availableBytes = 60_000,
                    isCheckingSolanaTransaction = false,
                    isPollingSubscriptionBalance = false,
                    currentStore = null,
                    totalReferrals = 1,
                    meanReliabilityWeight = 0.1,
                    launchRedeemTransferBalanceCodeSheet = {},
                    dailyBalanceBytes = 10_000
                )
            }
        }
    }
}