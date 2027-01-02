package com.bringyour.network.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.StackedLineChart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.bringyour.network.R
import com.bringyour.network.ui.account.AccountDetailPlaceholder
import com.bringyour.network.ui.account.AccountPagesScreen
import com.bringyour.network.ui.account.AccountRowsViewModel
import com.bringyour.network.ui.account.AccountScreen
import com.bringyour.network.ui.account.AccountSidecarRowsState
import com.bringyour.network.ui.account.AccountViewModel
import com.bringyour.network.ui.account.ApiKeysScreen
import com.bringyour.network.ui.account.ExtendersScreen
import com.bringyour.network.ui.account.GuestAccount
import com.bringyour.network.ui.account.GuestConversionSheet
import com.bringyour.network.ui.account.GuestPaidSignInAlert
import com.bringyour.network.ui.account.GuestPaidSignOut
import com.bringyour.network.ui.account.ImportExtendersScreen
import com.bringyour.network.ui.account.IntroFunnel
import com.bringyour.network.ui.account.LocalGuestPaidSignOut
import com.bringyour.network.ui.account.ManageDevicesScreen
import com.bringyour.network.ui.account.ProviderIdentitiesScreen
import com.bringyour.network.ui.account.SessionsScreen
import com.bringyour.network.ui.account.ShareExtendersScreen
import com.bringyour.network.ui.account.UpgradeEntry
import com.bringyour.network.ui.account.bridge.BridgeScreen
import com.bringyour.network.ui.account.netshares.NetworkSharesScreen
import com.bringyour.network.ui.account.cloud.CloudEntry
import com.bringyour.network.ui.account.cloud.CloudLinks
import com.bringyour.network.ui.account.cloud.CloudMachineLinks
import com.bringyour.network.ui.account.cloud.CloudMachinesScreen
import com.bringyour.network.ui.account.cloud.CloudSetupScreen
import com.bringyour.network.ui.account.connected.ApplicationsScreen
import com.bringyour.network.ui.account.connected.ConnectedAppsScreen
import com.bringyour.network.ui.account.lostkeys.LostKeysScreen
import com.bringyour.network.ui.account.lostkeys.TakeBackScreen
import com.bringyour.network.ui.account.page
import com.bringyour.network.ui.account.keys.openProviderKey
import com.bringyour.network.ui.account.keys.providerKeyToOpen
import com.bringyour.network.ui.account.name.LocalReportName
import com.bringyour.network.ui.account.name.NameAddressesScreen
import com.bringyour.network.ui.account.name.NameCaseScreen
import com.bringyour.network.ui.account.name.NameNoticeViewModel
import com.bringyour.network.ui.account.name.NamePageScreen
import com.bringyour.network.ui.account.name.NamePageViewModel
import com.bringyour.network.ui.account.name.NamePageWays
import com.bringyour.network.ui.account.name.NameReportScreen
import com.bringyour.network.ui.account.name.NameReturns
import com.bringyour.network.ui.account.name.NameRightsScreen
import com.bringyour.network.ui.account.plans.PlansScreen
import com.bringyour.network.ui.account.setup.RestoreScreen
import com.bringyour.network.ui.account.setup.SetUpScreen
import com.bringyour.network.ui.account.setup.WaitingScreen
import com.bringyour.network.ui.account.shown
import com.bringyour.network.ui.account.signout.LocalSignOutLinks
import com.bringyour.network.ui.account.signout.SignOutLinks
import com.bringyour.network.ui.account.signout.SignOutQuestionHost
import com.bringyour.network.ui.account.storage.LocalTakeout
import com.bringyour.network.ui.account.storage.OldVersionsScreen
import com.bringyour.network.ui.account.storage.StorageBringBackScreen
import com.bringyour.network.ui.account.storage.StorageCopiesScreen
import com.bringyour.network.ui.account.storage.StorageJoinFirstSheet
import com.bringyour.network.ui.account.storage.StorageJoinScreen
import com.bringyour.network.ui.account.storage.StorageLinks
import com.bringyour.network.ui.account.storage.StorageMoveLinks
import com.bringyour.network.ui.account.storage.StorageMoveScreen
import com.bringyour.network.ui.account.storage.StoragePairScreen
import com.bringyour.network.ui.account.storage.StorageScreen
import com.bringyour.network.ui.account.storage.TakeoutScreen
import com.bringyour.network.ui.account.storage.UnsentScreen
import com.bringyour.network.ui.account.team.AccountDomainsScreen
import com.bringyour.network.ui.account.team.DeviceApprovalScreen
import com.bringyour.network.ui.account.team.TeamInviteLinks
import com.bringyour.network.ui.account.team.TeamAskScreen
import com.bringyour.network.ui.account.team.TeamJoinScreen
import com.bringyour.network.ui.account.team.TeamScreen
import com.bringyour.network.ui.account.team.teamPlanWay
import com.bringyour.network.ui.balance_codes.BalanceCodesScreen
import com.bringyour.network.ui.blocked_regions.BlockedRegionsScreen
import com.bringyour.network.ui.bot.agents.BotAgentCardRoute
import com.bringyour.network.ui.bot.agents.BotAgentsFeedRoute
import com.bringyour.network.ui.bot.agents.botAgentsScreens
import com.bringyour.network.ui.bot.attached.AttachedTask
import com.bringyour.network.ui.bot.balance.BalanceScreen
import com.bringyour.network.ui.bot.balance.ComputeBalanceViewModel
import com.bringyour.network.ui.bot.balance.LocalPlanSheets
import com.bringyour.network.ui.bot.balance.PlanSheetHost
import com.bringyour.network.ui.bot.balance.shown
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.components.ComputeBarPlace
import com.bringyour.network.ui.components.ComputeBarUi
import com.bringyour.network.ui.components.LocalComputeBar
import com.bringyour.network.ui.bot.balance.computeBalanceRowValue
import com.bringyour.network.ui.bot.git.GitPages
import com.bringyour.network.ui.bot.folders.GivenFoldersRoute
import com.bringyour.network.ui.bot.folders.GivenFoldersScreen
import com.bringyour.network.ui.bot.git.GitRoute
import com.bringyour.network.ui.bot.git.GitScreen
import com.bringyour.network.ui.bot.intent.AgentSettingsRoute
import com.bringyour.network.ui.bot.intent.AgentSettingsScreen
import com.bringyour.network.ui.bot.intent.BotAgentInstructionsRoute
import com.bringyour.network.ui.bot.intent.BotAgentInstructionsScreen
import com.bringyour.network.ui.bot.kept.KeptRoute
import com.bringyour.network.ui.bot.leftopen.BotLeftOpenRoute
import com.bringyour.network.ui.bot.leftopen.botLeftOpenScreens
import com.bringyour.network.ui.bot.models.ModelSettingsScreen
import com.bringyour.network.ui.bot.models.PickerRoutes
import com.bringyour.network.ui.bot.models.PickerScreen
import com.bringyour.network.ui.bot.models.PickerTarget
import com.bringyour.network.ui.bot.programs.BotProgramsPage
import com.bringyour.network.ui.bot.run.botRunScreens
import com.bringyour.network.ui.bot.sessions.BotHarnessesRoute
import com.bringyour.network.ui.bot.sessions.BotRemoteSessionRoute
import com.bringyour.network.ui.bot.sessions.botPage
import com.bringyour.network.ui.bot.sessions.botSessionsScreens
import com.bringyour.network.ui.bot.sessions.openHarness
import com.bringyour.network.ui.bot.tiers.TiersScreen
import com.bringyour.network.ui.bot.tuning.TuningScreen
import com.bringyour.network.ui.burner.BurnerStartPanes
import com.bringyour.network.ui.burner.burnerScreens
import com.bringyour.network.ui.burner.tools.burnerStoreAction
import com.bringyour.network.ui.components.ConnectArrangement
import com.bringyour.network.ui.components.DialogAnchor
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.LocalBalanceFiguresLoad
import com.bringyour.network.ui.components.LocalDialogAnchor
import com.bringyour.network.ui.components.LocalUpgradeWaitForRefresh
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.LoginMode
import com.bringyour.network.ui.components.NavigationLayout
import com.bringyour.network.ui.components.ProSunglassesFlight
import com.bringyour.network.ui.components.URTextButton
import com.bringyour.network.ui.components.connectArrangementFor
import com.bringyour.network.ui.components.navigationLayoutFor
import com.bringyour.network.ui.components.nestedLinkBottomSheet.NestedLinkBottomSheet
import com.bringyour.network.ui.components.onTouchDown
import com.bringyour.network.ui.components.overlays.FullScreenOverlay
import com.bringyour.network.ui.components.overlays.OverlayMode
import com.bringyour.network.ui.components.overlays.WelcomeAnimatedMainOverlay
import com.bringyour.network.ui.components.proFlightPixelation
import com.bringyour.network.ui.components.recordDialogAnchor
import com.bringyour.network.ui.components.referral.LocalReferralCountLoad
import com.bringyour.network.ui.components.referral.LocalReferralEarnedGibPerDay
import com.bringyour.network.ui.components.referral.LocalReferralTerms
import com.bringyour.network.ui.components.referral.ReferralRoyalToast
import com.bringyour.network.ui.components.rememberProFlightClock
import com.bringyour.network.ui.components.rememberWindowLayout
import com.bringyour.network.ui.components.sideBySideSplit
import com.bringyour.network.ui.components.sidePaneWidth
import com.bringyour.network.ui.connect.BrowseLocationsScreen
import com.bringyour.network.ui.connect.ConnectDrawerState
import com.bringyour.network.ui.connect.ConnectScreen
import com.bringyour.network.ui.connect.ConnectViewModel
import com.bringyour.network.ui.connect.InsufficientBalanceNoticeEffect
import com.bringyour.network.ui.connect.LocationsListViewModel
import com.bringyour.network.ui.connect.LowDataWarningAlert
import com.bringyour.network.ui.connect.ReengagePrompts
import com.bringyour.network.ui.connect.providerlocations.MockLocationGuideScreen
import com.bringyour.network.ui.connect.providerlocations.MockLocationSection
import com.bringyour.network.ui.connect.providerlocations.ProviderLocationsScreen
import com.bringyour.network.ui.connect.rememberConnectDrawerState
import com.bringyour.network.ui.connect.rememberLocationListPosition
import com.bringyour.network.ui.connect.upgradeShowsFreeRefresh
import com.bringyour.network.ui.connection_region.CantReachRegionPrompt
import com.bringyour.network.ui.excluded_exit_locations.ExcludedExitLocationsScreen
import com.bringyour.network.ui.feedback.FeedbackScreen
import com.bringyour.network.ui.feedback.RateUrnetworkScreen
import com.bringyour.network.ui.introduction.FloatingIntroConnector
import com.bringyour.network.ui.introduction.IntroConnectorState
import com.bringyour.network.ui.introduction.IntroStepTimer
import com.bringyour.network.ui.introduction.IntroductionInitial
import com.bringyour.network.ui.introduction.IntroductionOffer
import com.bringyour.network.ui.introduction.IntroductionQuickConnect
import com.bringyour.network.ui.introduction.IntroductionReferral
import com.bringyour.network.ui.introduction.IntroductionSettings
import com.bringyour.network.ui.introduction.IntroductionUsageBar
import com.bringyour.network.ui.introduction.LocalIntroConnector
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTabMark
import com.bringyour.network.ui.kit.LocalAddSignIn
import com.bringyour.network.ui.kit.LocalLostKeys
import com.bringyour.network.ui.kit.LocalPendingApprovals
import com.bringyour.network.ui.kit.LocalRestoreExport
import com.bringyour.network.ui.kit.LocalSetUp
import com.bringyour.network.ui.kit.LocalSignedOutStorage
import com.bringyour.network.ui.kit.LocalTeamPlan
import com.bringyour.network.ui.kit.LocalWaiting
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.leaderboard.AccountLeaderboardScreen
import com.bringyour.network.ui.leaderboard.LeaderboardScreen
import com.bringyour.network.ui.limits.LocalSellsBiggerPlan
import com.bringyour.network.ui.profile.NetworkNameSheet
import com.bringyour.network.ui.profile.ProfileScreen
import com.bringyour.network.ui.profile.ProfileViewModel
import com.bringyour.network.ui.referrals.ReferralsScreen
import com.bringyour.network.ui.settings.DeveloperScreen
import com.bringyour.network.ui.settings.GuestSettings
import com.bringyour.network.ui.settings.HotspotProxyScreen
import com.bringyour.network.ui.settings.LicenseDetailScreen
import com.bringyour.network.ui.settings.LicensesScreen
import com.bringyour.network.ui.settings.LogViewerScreen
import com.bringyour.network.ui.settings.SettingsScreen
import com.bringyour.network.ui.settings.SettingsViewModel
import com.bringyour.network.ui.settings.SidecarSetting
import com.bringyour.network.ui.settings.SidecarSettingsLinks
import com.bringyour.network.ui.settings.VlessSettingsScreen
import com.bringyour.network.ui.settings.approvals.ApprovalsScreen
import com.bringyour.network.ui.settings.automaticapprovals.AutoApprovalsScreen
import com.bringyour.network.ui.settings.calendars.CalendarsScreen
import com.bringyour.network.ui.settings.connections.ConnectionsScreen
import com.bringyour.network.ui.settings.devices.OtherDevicesScreen
import com.bringyour.network.ui.settings.disclosures.DisclosuresScreen
import com.bringyour.network.ui.settings.assistants.AssistantsScreen
import com.bringyour.network.ui.settings.lastingapprovals.LastingApprovalsScreen
import com.bringyour.network.ui.settings.memory.SettingsMemoryRoute
import com.bringyour.network.ui.settings.skills.SettingsSkillsRoute
import com.bringyour.network.ui.settings.notifications.NoticeSettingsScreen
import com.bringyour.network.ui.settings.privacy.HumanInputPrompt
import com.bringyour.network.ui.settings.privacy.PrivacyScreen
import com.bringyour.network.ui.settings.toconfirm.SettingsToConfirmPlace
import com.bringyour.network.ui.settings.toconfirm.SettingsToConfirmScreen
import com.bringyour.network.ui.settings.toconfirm.settingsToConfirmRow
import com.bringyour.network.ui.shared.enums.PlanType
import com.bringyour.network.ui.shared.models.BundleStore
import com.bringyour.network.ui.shared.models.ProvideControlMode
import com.bringyour.network.ui.shared.models.SectionLoad
import com.bringyour.network.ui.shared.viewmodels.AccountPointsViewModel
import com.bringyour.network.ui.shared.viewmodels.NetworkReliabilityViewModel
import com.bringyour.network.ui.shared.viewmodels.OverlayViewModel
import com.bringyour.network.ui.shared.viewmodels.Plan
import com.bringyour.network.ui.shared.viewmodels.PlanViewModel
import com.bringyour.network.ui.shared.viewmodels.ReferralCelebration
import com.bringyour.network.ui.shared.viewmodels.ReferralCodeViewModel
import com.bringyour.network.ui.shared.viewmodels.SolanaPaymentViewModel
import com.bringyour.network.ui.shared.viewmodels.SubscriptionBalanceViewModel
import com.bringyour.network.ui.shell.DeviceClockSlot
import com.bringyour.network.ui.shell.LocalDeviceClockSaid
import com.bringyour.network.ui.shell.SectionLinks
import com.bringyour.network.ui.shell.ShellBarLine
import com.bringyour.network.ui.shell.ShellLanding
import com.bringyour.network.ui.shell.ShellLimitLine
import com.bringyour.network.ui.shell.openAppUpdate
import com.bringyour.network.ui.shell.ShellTabBadge
import com.bringyour.network.ui.shell.ShellTabName
import com.bringyour.network.ui.shell.ShellTap
import com.bringyour.network.ui.shell.ShellUpdateLine
import com.bringyour.network.ui.shell.ShellUi
import com.bringyour.network.ui.shell.ShellWarningLine
import com.bringyour.network.ui.shell.shellLinesTop
import com.bringyour.network.ui.shell.shellNavigation
import com.bringyour.network.ui.shell.shellTabSpoken
import com.bringyour.network.ui.stats.AppSplitRulesScreen
import com.bringyour.network.ui.stats.ContractStatsScreen
import com.bringyour.network.ui.stats.DnsSettingsScreen
import com.bringyour.network.ui.stats.SplitRulesScreen
import com.bringyour.network.ui.stats.TransportSettingsKind
import com.bringyour.network.ui.stats.TransportSettingsScreen
import com.bringyour.network.ui.support.SupportNoticesViewModel
import com.bringyour.network.ui.support.SupportRoute
import com.bringyour.network.ui.support.openSupport
import com.bringyour.network.ui.theme.BarBackground
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.NavSelected
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.upgrade.ChangeToYearlyScreen
import com.bringyour.network.ui.upgrade.CheckoutRefusal
import com.bringyour.network.ui.upgrade.CryptoInvoiceHost
import com.bringyour.network.ui.upgrade.OtherPlanNotice
import com.bringyour.network.ui.upgrade.PaymentMethodsScope
import com.bringyour.network.ui.upgrade.PaymentPastDueNotice
import com.bringyour.network.ui.upgrade.TrialQuestionHost
import com.bringyour.network.ui.upgrade.TrialStatusLine
import com.bringyour.network.ui.upgrade.UpgradeScreen
import com.bringyour.network.ui.upgrade.rememberPlanMethodSlot
import com.bringyour.network.ui.upgrade.rememberPlanPresentation
import com.bringyour.network.ui.upgrade.rememberPlanPurchaser
import com.bringyour.network.ui.wallet.BittensorConvertScreen
import com.bringyour.network.ui.wallet.BittensorKeyScreenRequests
import com.bringyour.network.ui.wallet.EarningsScreen
import com.bringyour.network.ui.wallet.EarningsViewModel
import com.bringyour.network.ui.wallet.NetworkReliabilityReading
import com.bringyour.network.ui.wallet.Top200ClaimScreen
import com.bringyour.network.ui.wallet.Top200ReminderPermissionEffect
import com.bringyour.network.ui.wallet.Top200SignLinks
import com.bringyour.network.ui.wallet.Top200SignScreen
import com.bringyour.network.ui.widgets.WidgetsScreen
import com.solana.mobilewalletadapter.clientlib.ActivityResultSender
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.bringyour.network.ui.account.storage.MOVE_HOME
import com.bringyour.network.ui.account.storage.MOVE_TO_DEVICE
import com.bringyour.network.ui.settings.privacy.erase.recordEraseScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainNavHost(
    earningsViewModel: EarningsViewModel,
    settingsViewModel: SettingsViewModel,
    planViewModel: PlanViewModel,
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    overlayViewModel: OverlayViewModel,
    animateIn: Boolean,
    link: com.bringyour.network.MainLink,
    activityResultSender: ActivityResultSender?,
    bundleStore: BundleStore?,
    isPro: Boolean,
    mainNavViewModel: MainNavViewModel = hiltViewModel<MainNavViewModel>(),
    referralCodeViewModel: ReferralCodeViewModel = hiltViewModel<ReferralCodeViewModel>(),
    connectViewModel: ConnectViewModel = hiltViewModel<ConnectViewModel>(),
    locationsListViewModel: LocationsListViewModel = hiltViewModel<LocationsListViewModel>(),
    networkReliabilityViewModel: NetworkReliabilityViewModel = hiltViewModel<NetworkReliabilityViewModel>(),
    solanaPaymentViewModel: SolanaPaymentViewModel = hiltViewModel<SolanaPaymentViewModel>(),
) {

    // the referral cap and bonus come from the server with the referral code;
    // everything signed-in reads them from here instead of hardcoding numbers
    val referralTerms by referralCodeViewModel.terms.collectAsState()
    // the usage bar's referral figures wait for the same read
    val referralCountLoad by referralCodeViewModel.codeLoad.collectAsState()
    // and the GiB per day the referrals earn, the snapshot's
    val referralEarnedGibPerDay by referralCodeViewModel.earnedGibPerDay.collectAsState()
    // the usage bar's balance figures: a spinner or the failure before a
    // balance loaded, never "0 B" (monitor alert 213)
    val balanceFiguresLoad by subscriptionBalanceViewModel.balanceFiguresLoad.collectAsState()
    // the window's size class and fold, for every layout below, its dialogs
    // and sheets included (ui/components/AdaptiveLayout.kt)
    val windowLayout = rememberWindowLayout()
    // the touch each dialog and sheet is opened from, so beside a fold it
    // opens on that touch's side (ui/components/FoldSafeDialogs.kt)
    val dialogAnchor = remember { DialogAnchor() }

    CompositionLocalProvider(
        LocalReferralTerms provides referralTerms,
        LocalReferralCountLoad provides referralCountLoad,
        LocalBalanceFiguresLoad provides balanceFiguresLoad,
        LocalReferralEarnedGibPerDay provides referralEarnedGibPerDay,
        LocalWindowLayout provides windowLayout,
        LocalDialogAnchor provides dialogAnchor,
    ) {
        // over every screen, to see where each touch goes down; its children
        // measure as they did directly in the window
        Box(
            modifier = Modifier.fillMaxSize().recordDialogAnchor(dialogAnchor).onTouchDown(mainNavViewModel.touched),
            propagateMinConstraints = true,
        ) {
        // the flavors that sell outside a store share one crypto invoice in the
        // activity (src/cryptoPay); on Play this is the content as it is
        PaymentMethodsScope {
        MainNavHostContent(
        earningsViewModel = earningsViewModel,
        settingsViewModel = settingsViewModel,
        planViewModel = planViewModel,
        subscriptionBalanceViewModel = subscriptionBalanceViewModel,
        overlayViewModel = overlayViewModel,
        animateIn = animateIn,
        link = link,
        activityResultSender = activityResultSender,
        bundleStore = bundleStore,
        isPro = isPro,
        mainNavViewModel = mainNavViewModel,
        referralCodeViewModel = referralCodeViewModel,
        connectViewModel = connectViewModel,
        locationsListViewModel = locationsListViewModel,
        networkReliabilityViewModel = networkReliabilityViewModel,
        solanaPaymentViewModel = solanaPaymentViewModel
        )
        }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainNavHostContent(
    earningsViewModel: EarningsViewModel,
    settingsViewModel: SettingsViewModel,
    planViewModel: PlanViewModel,
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    overlayViewModel: OverlayViewModel,
    animateIn: Boolean,
    link: com.bringyour.network.MainLink,
    activityResultSender: ActivityResultSender?,
    bundleStore: BundleStore?,
    isPro: Boolean,
    mainNavViewModel: MainNavViewModel = hiltViewModel<MainNavViewModel>(),
    referralCodeViewModel: ReferralCodeViewModel = hiltViewModel<ReferralCodeViewModel>(),
    connectViewModel: ConnectViewModel = hiltViewModel<ConnectViewModel>(),
    locationsListViewModel: LocationsListViewModel = hiltViewModel<LocationsListViewModel>(),
    networkReliabilityViewModel: NetworkReliabilityViewModel = hiltViewModel<NetworkReliabilityViewModel>(),
    solanaPaymentViewModel: SolanaPaymentViewModel = hiltViewModel<SolanaPaymentViewModel>(),
    // posts the notifications of support's replies while the conversation is off screen
    @Suppress("UNUSED_PARAMETER")
    supportNoticesViewModel: SupportNoticesViewModel = hiltViewModel<SupportNoticesViewModel>(),
) {

    val currentTopLevelRoute by mainNavViewModel.currentTopLevelRoute.collectAsState()
    val currentRoute by mainNavViewModel.currentRoute.collectAsState()
    val reliabilityWindow by networkReliabilityViewModel.reliabilityWindow.collectAsState()
    val totalReferralCount by referralCodeViewModel.totalReferralCount.collectAsState()
    val referralCode by referralCodeViewModel.referralCode.collectAsState()
    val referralCodeLoad by referralCodeViewModel.codeLoad.collectAsState()
    val pendingReferralCelebration by referralCodeViewModel.pendingCelebration.collectAsState()
    val pendingSolanaSubReference by solanaPaymentViewModel.pendingSolanaSubscriptionReference.collectAsState()
    val displayIntroFunnel by mainNavViewModel.displayIntroFunnel.collectAsState()
    val allowPromptIntroFunnel by mainNavViewModel.allowDisplayIntroFunnel.collectAsState()
    val hasActiveSubscription by subscriptionBalanceViewModel.hasActiveSubscription.collectAsState()
    // the account the purchase overlay names (support inbox 6546)
    val planAccountName by subscriptionBalanceViewModel.planAccountName.collectAsState()
    // the tabs that show, with their badges, and the migration bar above them
    // (ST1), as the sdk's shell says them: the five while the sidecar gate is
    // open, else the four the app always had
    val shell by mainNavViewModel.shell.collectAsState()
    val sidecarShell = shell.open
    // this device's wrong clock, as its Sidecar measures it
    val deviceClock by mainNavViewModel.deviceClock.collectAsState()

    val navItemColors = NavigationSuiteDefaults.itemColors(
        navigationBarItemColors = NavigationBarItemDefaults.colors(
            indicatorColor = Color.Transparent,
            selectedIconColor = NavSelected,
            // the shell's titles (Q-UI-18), in the selected tab's colour; today's tabs have none
            selectedTextColor = NavSelected,
        ),
        navigationRailItemColors = NavigationRailItemDefaults.colors(
            indicatorColor = Color.Transparent,
            selectedIconColor = NavSelected,
            selectedTextColor = NavSelected,
        ),
        navigationDrawerItemColors = NavigationDrawerItemDefaults.colors()
    )

    val customColors = NavigationSuiteDefaults.colors(
        navigationRailContainerColor = BarBackground,
        navigationBarContentColor = BarBackground,
        navigationBarContainerColor = BarBackground,
    )

    val windowLayout = LocalWindowLayout.current

    val lifecycleOwner = LocalLifecycleOwner.current

    val scope = rememberCoroutineScope()

    // hoisted here so re-tapping the connect tab can collapse it
    val connectActionsSheetState = rememberConnectDrawerState()

    // the bar or the rail from the window size class and posture, never the
    // device: the rail from medium width in a window at least 480 dp tall,
    // the bar otherwise and in tabletop (navigationLayoutFor). The shell's
    // named tabs take the rail in a lower window too, where it holds them,
    // smaller or without their names where the height is short
    val navigation = shellNavigation(windowLayout, shell.titled, shell.tabs.size)
    val navigationLayout = navigation.layout
    val navSuiteLayoutType = when (navigationLayout) {
        NavigationLayout.Rail -> NavigationSuiteType.NavigationRail
        NavigationLayout.BottomBar -> NavigationSuiteType.NavigationBar
    }

    val navController = rememberNavController()

    val nestedLinkScaffoldState = rememberBottomSheetScaffoldState(
        bottomSheetState = rememberStandardBottomSheetState(
            initialValue = if (link.defaultLocation != null) SheetValue.Expanded else SheetValue.Hidden,
            skipHiddenState = false
        )
    )

    DisposableEffect(Unit) {

        val listener = NavController.OnDestinationChangedListener { _, destination, _ ->

            val route = Route.fromString(destination.route ?: "")
            // a screen reached by back, a link or a cross-link selects its tab
            TopLevelScaffoldRoutes.entries.firstOrNull { it.root == route }?.let { tab ->
                if (currentTopLevelRoute != tab) {
                    mainNavViewModel.setCurrentTopLevelRoute(tab)
                }
            }

            mainNavViewModel.setCurrentRoute(route)
        }

        navController.addOnDestinationChangedListener(listener)

        onDispose {
            navController.removeOnDestinationChangedListener(listener)
        }
    }

    // shows a tab as it was left
    val showTopLevelRoute: (TopLevelScaffoldRoutes) -> Unit = { screen ->
        navController.navigate(screen.route) {
            // from https://developer.android.com/develop/ui/compose/navigation#bottom-nav
            // Pop up to the start destination of the graph to
            // avoid building up a large stack of destinations
            // on the back stack as users select items
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            // Avoid multiple copies of the same destination when
            // reselecting the same item
            launchSingleTop = true
            // Restore state when reselecting a previously selected item
            restoreState = true
        }
    }

    /**
     * Select a bottom-bar tab. The bar's own onClick and the dashboard widget both
     * go through here, so a re-tap pops the tab to its root (and collapses the
     * connect drawer) the same way from either entry. What a tap does is the
     * sdk's shell's to say.
     */
    val selectTopLevelRoute: (TopLevelScaffoldRoutes) -> Unit = { screen ->

        when (mainNavViewModel.tabTap(currentTopLevelRoute, screen, currentRoute == screen.root)) {
            ShellTap.POP_TO_ROOT -> navController.popBackStack(screen.root, inclusive = false)
            ShellTap.FOLD_DRAWER -> scope.launch { connectActionsSheetState.partialExpand() }
            ShellTap.OPEN -> showTopLevelRoute(screen)
        }
        mainNavViewModel.setCurrentTopLevelRoute(screen)
    }

    // the bar's tabs changed: the selected one stays where the bar still has
    // it, which may draw another screen, else Connect
    LaunchedEffect(shell.tabs.map { it.screenId }) {
        val tabId = mainNavViewModel.tabAfterChange(currentTopLevelRoute)
        val tab = shell.tabs.firstOrNull { it.id == tabId }?.route ?: TopLevelScaffoldRoutes.CONNECT_CONTAINER
        if (tab != currentTopLevelRoute) {
            showTopLevelRoute(tab)
            mainNavViewModel.setCurrentTopLevelRoute(tab)
        }
    }

    /**
     * A Home Screen widget tap asked for a screen (MainApplication.widgetRoute,
     * set by QuickConnectActivity): go to the connect tab, then push the
     * provider details or the client contract details on top. Observed as a
     * flow so it works whether the app was cold-started for the tap or was
     * already running behind the launcher.
     */
    val widgetApp = androidx.compose.ui.platform.LocalContext.current.applicationContext as? com.bringyour.network.MainApplication
    val widgetRoute = askedInFront(widgetApp?.widgetRoute ?: kotlinx.coroutines.flow.MutableStateFlow<String?>(null))
    if (sidecarShell && widgetApp != null) {
        com.bringyour.network.ui.bot.providers.ProviderDialog(widgetApp.providerInbox)
    }

    // carries out where a link lands: the tab, then the screens on it
    val openLanding: (ShellLanding) -> Unit = { landing ->
        shell.tabs.firstOrNull { it.id == landing.tabId }?.route?.let { tab ->
            if (landing.tap) {
                // the dashboard widget and the "connect" email link do what a tap on the Connect tab does
                selectTopLevelRoute(tab)
            } else if (tab != currentTopLevelRoute) {
                // the tab that shows stays as it stands, with what is open over its page
                showTopLevelRoute(tab)
                mainNavViewModel.setCurrentTopLevelRoute(tab)
            }
        }
        navController.openShellScreens(landing, sidecarShell)
    }

    val widgetRouteTab = remember(widgetRoute) { currentTopLevelRoute }
    LaunchedEffect(widgetRoute, shell.settled) {
        val route = widgetRoute ?: return@LaunchedEffect
        val toComputeBalance = route == com.bringyour.network.QuickConnectActivity.ROUTE_COMPUTE_BALANCE
        // as a link to a section below: it waits until it is known whether the shell is open
        if (toComputeBalance && !shell.settled) return@LaunchedEffect
        widgetApp?.widgetRoute?.value = null
        if (route.startsWith(com.bringyour.network.ui.bot.providers.PROVIDER_ROUTE_PREFIX)) {
            if (sidecarShell) widgetApp?.providerInbox?.openNotification(route)
            return@LaunchedEffect
        }
        if (route == com.bringyour.network.QuickConnectActivity.ROUTE_HOTSPOT_PROXY) {
            // a device's join notification, tapped: the Hotspot proxy screen,
            // over Settings. From the account root, so a tab restored with
            // Settings or the screen on it, or a second tap, keeps one of each
            selectTopLevelRoute(TopLevelScaffoldRoutes.ACCOUNT_CONTAINER)
            navController.popBackStack(Route.Account, inclusive = false)
            navController.navigate(Route.Settings)
            navController.navigate(Route.HotspotProxy)
            return@LaunchedEffect
        }
        if (toComputeBalance) {
            if (currentTopLevelRoute != widgetRouteTab) return@LaunchedEffect
            if (!sidecarShell) {
                // where every link to a page that the closed shell doesn't have lands
                mainNavViewModel.landing("connect")?.let(openLanding)
                return@LaunchedEffect
            }
            // a widget's compute balance bar, tapped: T7, one of it, from the account root as the hotspot proxy's above
            selectTopLevelRoute(TopLevelScaffoldRoutes.ACCOUNT_CONTAINER)
            navController.popBackStack(Route.Account, inclusive = false)
            navController.navigate(Route.ComputeBalance)
            return@LaunchedEffect
        }
        if (route == com.bringyour.network.QuickConnectActivity.ROUTE_LEFT_OPEN) {
            // the week's notice of open work, tapped: the list over the Bot's own page, one of it
            if (sidecarShell) {
                selectTopLevelRoute(TopLevelScaffoldRoutes.BOT_CONTAINER)
                navController.popBackStack(Route.BotHome, inclusive = false)
                navController.navigate(BotLeftOpenRoute())
            }
            return@LaunchedEffect
        }
        if (route == com.bringyour.network.QuickConnectActivity.ROUTE_TOP200_CLAIM) {
            // the Top 200 claim's notification, tapped: its screen over Earnings, one of
            // each, from the account root as the hotspot proxy's above
            selectTopLevelRoute(TopLevelScaffoldRoutes.ACCOUNT_CONTAINER)
            navController.popBackStack(Route.Account, inclusive = false)
            navController.navigate(Route.Earnings)
            navController.navigate(Route.Top200Claim)
            return@LaunchedEffect
        }
        mainNavViewModel.landing(route)?.let(openLanding)
    }

    // a sidecar page that needs a new sign-in leads a guest to this first
    val addSignIn: () -> Unit = remember(navController) {
        { navController.navigate(Route.GuestConversion) { launchSingleTop = true } }
    }

    // and one that waits for the account's first device leads here
    val setUp: () -> Unit = remember(navController) {
        { navController.navigate(Route.SetUp) { launchSingleTop = true } }
    }

    // or here, where the network runs and this device isn't in it yet
    val waiting: () -> Unit = remember(navController) {
        { navController.navigate(Route.Waiting) { launchSingleTop = true } }
    }

    // or here, where a restore from an export has begun
    val restoreExport: () -> Unit = remember(navController) {
        { navController.navigate(Route.RestoreExport) { launchSingleTop = true } }
    }

    // or here, where this device lost its keys
    val lostKeys: () -> Unit = remember(navController) {
        { navController.navigate(Route.LostKeys) { launchSingleTop = true } }
    }

    // or here, where this would be the first device of a Team that nobody has paid for yet
    val team: () -> Unit = remember(navController) {
        { navController.navigate(Route.Team) { launchSingleTop = true } }
    }
    val teamPlan: @Composable () -> (() -> Unit)? = { teamPlanWay(team) }

    // what the question before a sign-out leads to instead
    val signOutLinks = remember(navController) {
        SignOutLinks(
            // on a device that is set up the set-up page makes a code
            recoveryCode = setUp,
            devices = { navController.navigate(Route.OtherDevices) { launchSingleTop = true } },
            unsavedWork = { navController.navigate(KeptRoute) { launchSingleTop = true } },
            storage = { navController.navigate(Route.Storage) { launchSingleTop = true } },
        )
    }

    // the readable copy of everything, from where a plan, an account or a Team ends
    val openTakeout: (() -> Unit)? = if (sidecarShell) ({ navController.navigate(Route.Takeout) { launchSingleTop = true } }) else null
    // out of the network with its storage still here: what says so has the way to Storage
    val keepsSignedOutStorage by mainNavViewModel.signedOutStorage.collectAsState()
    val signedOutStorage: (() -> Unit)? =
        if (sidecarShell && keepsSignedOutStorage) ({ navController.navigate(Route.Storage) { launchSingleTop = true } }) else null

    val openPendingApprovals: (() -> Unit)? =
        if (sidecarShell) ({ navController.navigate(Route.PendingApprovals) { launchSingleTop = true } }) else null

    // the feedback survey: its own tab, or a page of Settings once the
    // conversation took the tab (Q-UI-16)
    val openFeedbackSurvey: () -> Unit = {
        if (sidecarShell) {
            mainNavViewModel.surveyLanding()?.let(openLanding)
        } else {
            selectTopLevelRoute(TopLevelScaffoldRoutes.SUPPORT)
        }
    }

    // the ur.io bridge returned a signed wallet-connect challenge: show the earnings
    // screen, where the view model validates and attaches the coldkey
    val pendingEarningsNavigation by earningsViewModel.pendingEarningsNavigation.collectAsState()
    LaunchedEffect(pendingEarningsNavigation) {
        if (!pendingEarningsNavigation) {
            return@LaunchedEffect
        }
        earningsViewModel.consumeEarningsNavigation()
        selectTopLevelRoute(TopLevelScaffoldRoutes.ACCOUNT_CONTAINER)
        navController.navigate(Route.Earnings)
    }

    // Back up first (sign out, account deletion) and the payout key's reminder:
    // Earnings, which opens its Key screen once the key's flow is ready
    val pendingKeyScreenNavigation by BittensorKeyScreenRequests.navigation.collectAsState()
    LaunchedEffect(pendingKeyScreenNavigation) {
        if (!BittensorKeyScreenRequests.consumeNavigation(pendingKeyScreenNavigation)) {
            return@LaunchedEffect
        }
        selectTopLevelRoute(TopLevelScaffoldRoutes.ACCOUNT_CONTAINER)
        // the account stack it restores may already end on Earnings: that one
        // opens the Key screen, rather than a second Earnings on top of it
        navController.navigate(Route.Earnings) {
            launchSingleTop = true
        }
    }

    // an invitation to a Team, opened from its link: the page that joins takes it, once (TM2)
    val teamInvite by TeamInviteLinks.waiting.collectAsState()
    LaunchedEffect(teamInvite) {
        val shown = navController.currentDestination
        // either page takes the invitation into its own field
        if (teamInvite == null || shown?.hasRoute<Route.TeamJoin>() == true || shown?.hasRoute<Route.TeamAsk>() == true) {
            return@LaunchedEffect
        }
        selectTopLevelRoute(TopLevelScaffoldRoutes.ACCOUNT_CONTAINER)
        navController.navigate(Route.TeamJoin) {
            launchSingleTop = true
        }
    }

    // X's answer to a claim of the network's name: its page takes it, once
    val nameReturn by NameReturns.waiting.collectAsState()
    LaunchedEffect(nameReturn) {
        if (nameReturn == null || navController.currentDestination?.hasRoute<Route.NetworkName>() == true) {
            return@LaunchedEffect
        }
        selectTopLevelRoute(TopLevelScaffoldRoutes.ACCOUNT_CONTAINER)
        navController.navigate(Route.NetworkName) {
            launchSingleTop = true
        }
    }

    val openTeamAsk = {
        selectTopLevelRoute(TopLevelScaffoldRoutes.ACCOUNT_CONTAINER)
        navController.navigate(Route.TeamAsk) {
            launchSingleTop = true
        }
    }

    // whoever joined a Team here and opened it: this device asks to be let in with the same invitation (TM2)
    val teamJoinedWith by TeamInviteLinks.joinedWith.collectAsState()
    LaunchedEffect(teamJoinedWith, sidecarShell) {
        if (teamJoinedWith == null || !sidecarShell || navController.currentDestination?.hasRoute<Route.TeamAsk>() == true) {
            return@LaunchedEffect
        }
        openTeamAsk()
    }

    // a link to one of the app's sections (Q-UI-34), once it is known which
    // tabs show. Someone who went to another tab meanwhile stays there
    val sectionLink = askedInFront(SectionLinks.waiting)
    val sectionLinkTab = remember(sectionLink) { currentTopLevelRoute }
    LaunchedEffect(sectionLink, shell.settled) {
        if (sectionLink == null || !shell.settled) {
            return@LaunchedEffect
        }
        val section = SectionLinks.take()
        if (section != null && currentTopLevelRoute == sectionLinkTab) {
            mainNavViewModel.landing(section)?.let(openLanding)
        }
    }

    // a ur://top200/sign app link: open the sign screen whatever the Top 200 state;
    // the screen takes the link, which only fills its field
    val pendingTop200SignNavigation by Top200SignLinks.navigation.collectAsState()
    LaunchedEffect(pendingTop200SignNavigation) {
        if (!pendingTop200SignNavigation) {
            return@LaunchedEffect
        }
        Top200SignLinks.consumeNavigation()
        if (navController.currentDestination?.hasRoute<Route.Top200Sign>() == true) {
            return@LaunchedEffect
        }
        selectTopLevelRoute(TopLevelScaffoldRoutes.ACCOUNT_CONTAINER)
        navController.navigate(Route.Top200Sign)
    }

    // the notification permission, once the Top 200 claim first has a moment to say
    Top200ReminderPermissionEffect()

    InsufficientBalanceNoticeEffect(
        connectViewModel = connectViewModel,
        isPro = isPro,
        isPollingSubscriptionBalance = subscriptionBalanceViewModel.isPollingSubscriptionBalance,
    )

    // little data left before the balance runs out (MainApplication.lowDataWarning).
    // Not over the intro funnel, which stands in for the main screens: it waits
    // until the funnel closes
    if (!displayIntroFunnel) {
        LowDataWarningAlert(
            isPro = isPro,
            onUpgrade = {
                if (navController.currentDestination?.hasRoute<Route.Upgrade>() != true) {
                    navController.navigateToUpgrade(com.bringyour.sdk.Sdk.PaywallEntryPointOutOfData)
                }
            },
        )
    }

    /**
     * For initial intro funnel prompting
     */
    val isGuestNetworkForIntro by subscriptionBalanceViewModel.isGuestNetwork.collectAsState()
    // a refreshed guest is a guest only once the balance has loaded
    val guestStatusKnownForIntro by subscriptionBalanceViewModel.guestStatusKnown.collectAsState()
    LaunchedEffect(isPro, allowPromptIntroFunnel, isGuestNetworkForIntro, guestStatusKnownForIntro) {

        // the intro sells a plan; a guest network is not sold one (GuestAccount),
        // and it waits until the guest status is known
        when (GuestAccount.introFunnel(
            isPro = isPro,
            isGuest = isGuestNetworkForIntro,
            guestStatusKnown = guestStatusKnownForIntro,
            allowPrompt = allowPromptIntroFunnel,
        )) {
            IntroFunnel.Hide -> mainNavViewModel.setDisplayIntroFunnel(false)
            IntroFunnel.Show -> {
                // display intro funnel
                mainNavViewModel.setDisplayIntroFunnel(true)
                // set time last prompted in localstorage
                mainNavViewModel.setIntroFunnelLastPrompted()
            }
            IntroFunnel.Unchanged -> {}
        }

    }

    // in-app re-engagement (ReengageInAppOwner): the welcome-back sheet on the
    // first start after a long quiet stretch, the offer of Always-on VPN after
    // a connection, and the one-time product-updates prompt. Never over the
    // intro funnel, or while it may still come: the pair is read as the
    // scaffold's readiness tag reads it. The sheet's Connect is the Connect
    // button's; the prompt's Open Settings opens account Settings at the
    // product-updates row
    ReengagePrompts(
        mainReady = postLoginMainNavigationReady(
            isPro = isPro,
            isGuest = isGuestNetworkForIntro,
            guestStatusKnown = guestStatusKnownForIntro,
            allowPrompt = mainNavViewModel.allowDisplayIntroFunnel.value,
            introDisplayed = mainNavViewModel.displayIntroFunnel.value,
        ),
        connect = { connectViewModel.connect(connectViewModel.selectedLocation) },
        openFeedback = openFeedbackSurvey,
        openProductUpdatesSettings = {
            selectTopLevelRoute(TopLevelScaffoldRoutes.ACCOUNT_CONTAINER)
            navController.navigateToSettingsForProductUpdatesPrompt()
        },
    )

    // a Play purchase was paid in this session: it cannot be refused, so a network
    // the balance then reads as a legacy guest adds its sign-in method now
    // (a server that takes a guest's payment says when to ask: the alert below)
    var purchasePaid by rememberSaveable { mutableStateOf(false) }
    val guestCanPayAfterPurchase by subscriptionBalanceViewModel.guestCanPay.collectAsState()
    LaunchedEffect(purchasePaid, isGuestNetworkForIntro) {
        if (GuestAccount.asksForSignIn(purchased = purchasePaid, isGuest = isGuestNetworkForIntro, guestCanPay = guestCanPayAfterPurchase)) {
            purchasePaid = false
            navController.navigate(Route.GuestConversion)
        }
    }

    // a guest that has paid is asked to add a sign-in: the sdk says when, this
    // start and every later one until there is one. After the celebration of the
    // payment, and not over the intro funnel
    val guestSignInAsked by subscriptionBalanceViewModel.guestSignInAsked.collectAsState()
    val overlayShowing by overlayViewModel.showing.collectAsState()
    if (guestSignInAsked && !overlayShowing && !displayIntroFunnel) {
        GuestPaidSignInAlert(
            addSignIn = {
                // asked for this start: closing the sheet without one doesn't ask again
                subscriptionBalanceViewModel.putOffGuestSignIn()
                navController.navigate(Route.GuestConversion)
            },
            putOff = { subscriptionBalanceViewModel.putOffGuestSignIn() },
        )
    }

    /**
     * On upgrade success, if in the intro funnel, close flow
     */
    LaunchedEffect(Unit) {
        planViewModel.upgradeSuccessSequence.collect { sequence ->
            if (!planViewModel.consumeUpgradeSuccessSequence(sequence)) {
                return@collect
            }
            purchasePaid = true

            // the celebration flight plays over the "Nicely done" overlay
            overlayViewModel.launchSunglassesFlight()
            overlayViewModel.launch(OverlayMode.Upgrade)
            subscriptionBalanceViewModel.pollSubscriptionBalance()

            if (mainNavViewModel.displayIntroFunnel.value) {
                mainNavViewModel.setDisplayIntroFunnel(false)
            } else {
                navController.popBackStack()
            }
        }
    }

    /**
     * A Stripe sheet / pay page / checkout-return purchase the server has confirmed
     * (SubscriptionBalanceViewModel.confirmPurchase). The overlay launches only now,
     * never when the payment UI merely reported success.
     */
    LaunchedEffect(Unit) {
        subscriptionBalanceViewModel.purchaseConfirmedSequence.collect { sequence ->
            if (!subscriptionBalanceViewModel.consumePurchaseConfirmedSequence(sequence)) {
                return@collect
            }

            overlayViewModel.launchSunglassesFlight()
            overlayViewModel.launch(OverlayMode.Upgrade)
        }
    }

    /**
     * The server refused a purchase for a guest network the app did not know
     * about (SubscriptionBalanceViewModel.guestSignInRequired), which now reads
     * as a guest: the upgrade route shows the add-sign-in sheet in place of
     * checkout, and the intro funnel hides itself, so a refusal from the intro
     * opens the upgrade route on that sheet.
     */
    LaunchedEffect(Unit) {
        subscriptionBalanceViewModel.guestSignInRequiredSequence.collect { sequence ->
            if (!subscriptionBalanceViewModel.consumeGuestSignInRequiredSequence(sequence)) {
                return@collect
            }

            if (navController.currentDestination?.hasRoute<Route.Upgrade>() != true) {
                navController.navigateToUpgrade(com.bringyour.sdk.Sdk.PaywallEntryPointOther)
            }
        }
    }

    /**
     * A payment for Pro was stopped before the store opened, since the network
     * is a Team: its own plan's page instead, in place of what sold Pro. An app
     * without the Sidecar's pages has none, and says that it can't be bought here.
     */
    val opensTeamPages by rememberUpdatedState(sidecarShell)
    val teamPlanContext = LocalContext.current
    LaunchedEffect(Unit) {
        subscriptionBalanceViewModel.teamPlanSequence.collect { sequence ->
            if (!subscriptionBalanceViewModel.consumeTeamPlanSequence(sequence)) {
                return@collect
            }
            if (!opensTeamPages) {
                planViewModel.setChangePlanError(teamPlanContext.getString(R.string.account_isn_t_ready_for_purchases))
                return@collect
            }
            mainNavViewModel.setDisplayIntroFunnel(false)
            if (navController.currentDestination?.hasRoute<Route.Upgrade>() == true) {
                navController.popBackStack()
            }
            navController.navigate(Route.Team) { launchSingleTop = true }
            navController.currentBackStackEntry?.savedStateHandle?.set(WANTED_TEAM_PLAN, true)
        }
    }

    /**
     * Every billing error reaches the user, with a way out.
     *
     * `changePlanError` was set in half a dozen places -- a declined card, a billing
     * client failure, "Network not found" -- and rendered nowhere. A failed purchase
     * therefore looked exactly like nothing happening: the spinner stopped and the user
     * was left staring at the plan screen with no idea what went wrong or what to do.
     *
     * A payment error the user cannot see is a payment error they will hit again, so
     * this always offers the remedy (try again) rather than just reporting the failure.
     */
    // a network-level failure reaching URnetwork offers the connection
    // region picker; it never changes the region by itself
    CantReachRegionPrompt()

    // after a crash, whether to send its report
    CrashReportDialog()

    VpnBlockedByAndroidPrompt()

    BackgroundRestrictedPrompt(
        mainReady = postLoginMainNavigationReady(
            isPro = isPro,
            isGuest = isGuestNetworkForIntro,
            guestStatusKnown = guestStatusKnownForIntro,
            allowPrompt = mainNavViewModel.allowDisplayIntroFunnel.value,
            introDisplayed = mainNavViewModel.displayIntroFunnel.value,
        ),
    )

    planViewModel.changePlanError?.let { changePlanError ->
        PurchaseErrorDialog(changePlanError, planViewModel.retryUpgrade) { planViewModel.setChangePlanError(null) }
    }

    /**
     * The post-payment confirmation poll exhausted its 2-minute budget without the
     * server confirming the subscription. This used to end in a log line
     * ("polling timed out") -- the honest terminal state is: payment received,
     * confirmation still in flight, the plan updates by itself, do not buy again.
     */
    var showConfirmationDelayedDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        subscriptionBalanceViewModel.confirmationTimedOutSequence.collect { sequence ->
            if (!subscriptionBalanceViewModel.consumeConfirmationTimedOutSequence(sequence)) {
                return@collect
            }

            showConfirmationDelayedDialog = true
        }
    }

    /**
     * The purchase is persisted client-side but the server never gave a terminal
     * answer to the report within the bounded in-session retries (Play flavor). Same
     * honest terminal state as the poll timeout: payment received, confirmation in
     * flight, do not buy again -- the daily reconcile worker carries the report.
     */
    LaunchedEffect(Unit) {
        planViewModel.purchaseReportDeferredSequence.collect { sequence ->
            if (!planViewModel.consumePurchaseReportDeferredSequence(sequence)) {
                return@collect
            }

            purchasePaid = true
            showConfirmationDelayedDialog = true
        }
    }

    /**
     * The Solana return-path check passed the old 20 s cap: say it is still checking
     * rather than going quiet. If it runs out its two minutes, the confirmation-delayed
     * notice follows -- without the "Payment received" title, since the app cannot
     * know the wallet sent anything.
     */
    val solanaStillCheckingMessage = stringResource(id = R.string.solana_payment_still_checking)
    val navHostContext = LocalContext.current
    LaunchedEffect(Unit) {
        subscriptionBalanceViewModel.solanaStillCheckingSequence.collect { sequence ->
            if (!subscriptionBalanceViewModel.consumeSolanaStillCheckingSequence(sequence)) {
                return@collect
            }

            Toast.makeText(navHostContext, solanaStillCheckingMessage, Toast.LENGTH_LONG).show()
        }
    }

    var showSolanaCheckDelayedDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        subscriptionBalanceViewModel.solanaCheckTimedOutSequence.collect { sequence ->
            if (!subscriptionBalanceViewModel.consumeSolanaCheckTimedOutSequence(sequence)) {
                return@collect
            }

            showSolanaCheckDelayedDialog = true
        }
    }

    if (showSolanaCheckDelayedDialog) {
        FoldSafeAlertDialog(
            onDismissRequest = { showSolanaCheckDelayedDialog = false },
            text = { Text(stringResource(id = R.string.payment_confirmation_delayed)) },
            confirmButton = {
                URTextButton(onClick = { showSolanaCheckDelayedDialog = false }) {
                    Text(stringResource(id = R.string.close))
                }
            }
        )
    }

    // a refused card purchase was not received: its refusal replaces the notice
    val purchaseRefusal = subscriptionBalanceViewModel.purchaseRefusal

    if (showConfirmationDelayedDialog && purchaseRefusal == null) {
        FoldSafeAlertDialog(
            onDismissRequest = { showConfirmationDelayedDialog = false },
            title = { Text(stringResource(id = R.string.payment_received_title)) },
            text = { Text(stringResource(id = R.string.payment_confirmation_delayed)) },
            confirmButton = {
                URTextButton(onClick = { showConfirmationDelayedDialog = false }) {
                    Text(stringResource(id = R.string.close))
                }
            }
        )
    }

    /**
     * A card purchase the server refused when the app reported it
     * (SubscriptionBalanceViewModel.purchaseRefusal): a yearly trial whose card
     * failed its CVC check, or whose bank declined the card check (CheckoutRefusal
     * words each). There is no Pro, and the card was detached, so it is
     * never charged. The purchase confirmation has ended, so the "Payment received"
     * notice never follows, and one already up (the refusal came after the
     * confirmation gave up) is closed. Try again opens Get Pro, where the plan
     * button asks the server for a new payment sheet or pay page.
     *
     * A yearly trial whose card or account already had one is asked about instead
     * (TrialQuestionHost): subscribe now, or not (owner 2026-12-22). It is composed
     * always: the purchase its other way starts goes on after the refusal is gone.
     */
    LaunchedEffect(purchaseRefusal) {
        if (purchaseRefusal != null) {
            showConfirmationDelayedDialog = false
        }
    }

    TrialQuestionHost(
        refusal = purchaseRefusal,
        planViewModel = planViewModel,
        subscriptionBalanceViewModel = subscriptionBalanceViewModel,
        onSubscribed = {
            if (navController.currentDestination?.hasRoute<Route.Upgrade>() == true) {
                navController.popBackStack()
            }
        },
    ) { refusal ->
        val refusalContext = LocalContext.current
        FoldSafeAlertDialog(
            onDismissRequest = { subscriptionBalanceViewModel.dismissPurchaseRefusal() },
            title = { Text(stringResource(id = R.string.payment_problem)) },
            text = {
                // the reader's line for the refusal, else the server's words
                Text(CheckoutRefusal.reportRefusedMessage(refusal) { id -> refusalContext.getString(id) })
            },
            confirmButton = {
                URTextButton(
                    onClick = {
                        subscriptionBalanceViewModel.dismissPurchaseRefusal()
                        if (navController.currentDestination?.hasRoute<Route.Upgrade>() != true) {
                            navController.navigateToUpgrade(com.bringyour.sdk.Sdk.PaywallEntryPointPaymentFailed)
                        }
                    }
                ) {
                    Text(stringResource(id = R.string.try_again))
                }
            },
            dismissButton = {
                URTextButton(onClick = { subscriptionBalanceViewModel.dismissPurchaseRefusal() }) {
                    Text(stringResource(id = R.string.close))
                }
            }
        )
    }

    /**
     * The server verified the Play purchase but it belongs to a different network
     * than the one logged in. The purchase is real (it stays acknowledged so Play
     * does not auto-refund it) and the linked network is the one credited -- so no
     * success overlay here, just the honest way out: use the account it was
     * purchased under.
     */
    var showPurchaseWrongNetworkDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        planViewModel.purchaseWrongNetworkSequence.collect { sequence ->
            if (!planViewModel.consumePurchaseWrongNetworkSequence(sequence)) {
                return@collect
            }

            showPurchaseWrongNetworkDialog = true
        }
    }

    if (showPurchaseWrongNetworkDialog) {
        FoldSafeAlertDialog(
            onDismissRequest = { showPurchaseWrongNetworkDialog = false },
            text = { Text(stringResource(id = R.string.subscription_purchased_under_different_account)) },
            confirmButton = {
                URTextButton(onClick = { showPurchaseWrongNetworkDialog = false }) {
                    Text(stringResource(id = R.string.close))
                }
            }
        )
    }

    /**
     * A purchase Play accepted but has not completed (awaiting approval, or an
     * out-of-band payment). There is nothing to poll for -- the PURCHASED state does
     * not arrive now -- so just tell the user, and do not close the screen or claim an
     * upgrade.
     *
     * Without this the pending case was silent: the spinner stopped, nothing else
     * happened, and the user concluded the purchase had failed and bought again.
     */
    LaunchedEffect(Unit) {
        planViewModel.purchasePendingSequence.collect { sequence ->
            if (!planViewModel.consumePurchasePendingSequence(sequence)) {
                return@collect
            }

            overlayViewModel.launch(OverlayMode.PurchasePending)
        }
    }

    /**
     * Recovered Play purchases should refresh entitlement state without closing the current screen.
     */
    LaunchedEffect(Unit) {
        planViewModel.restoredSubscriptionSequence.collect { sequence ->
            if (!planViewModel.consumeRestoredSubscriptionSequence(sequence)) {
                return@collect
            }

            overlayViewModel.launch(OverlayMode.Upgrade)
            subscriptionBalanceViewModel.pollSubscriptionBalance()
        }
    }

    /**
     * This is for listening to Solana Wallet subscriptions
     * If there is a pending sub reference + the app regains focus, we start polling the subscription balance.
     * The reference is persisted (it survives the app being killed while the wallet is
     * in front) and is only dropped once the check is confirmed or timed out. Only an
     * earlier version of the app records one now: USDC is sold through the crypto
     * invoice (CryptoInvoiceHost), which follows its own payment.
     */
    DisposableEffect(lifecycleOwner, pendingSolanaSubReference) {

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (!pendingSolanaSubReference.isNullOrEmpty()) {
                    scope.launch {
                        // a restart after process death lost the in-memory expectation
                        solanaPaymentViewModel.pendingSolanaPayment?.let { payment ->
                            if (payment.plan.isNotEmpty()) {
                                subscriptionBalanceViewModel.expectSolanaPurchase(payment.plan, payment.amountUsd)
                            }
                        }
                        // poll subscription balance until it's updated
                        subscriptionBalanceViewModel.pollSolanaTransaction(
                            onFinished = {
                                solanaPaymentViewModel.clearPendingSolanaPayment()
                            }
                        )
                    }
                }
            }
        }

        if (pendingSolanaSubReference != null) {
            lifecycleOwner.lifecycle.addObserver(observer)
        }

        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(lifecycleOwner) {

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                mainNavViewModel.refreshTokenOnForeground()
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // a sign out that would lose what a guest paid for asks first, and its
    // first button opens what the request after the payment opens
    val guestPaidSignOut = remember(subscriptionBalanceViewModel, navController) {
        GuestPaidSignOut(
            asks = subscriptionBalanceViewModel::asksBeforeSignOut,
            addSignIn = {
                subscriptionBalanceViewModel.putOffGuestSignIn()
                navController.navigate(Route.GuestConversion)
            },
        )
    }

    // the plan sheets over whichever screen asks for one, and in the introduction over the compute balance it opened
    val planSheets: @Composable (@Composable () -> Unit) -> Unit = { content ->
        // what a sheet leads to is behind the introduction, which it ends
        val leading: (() -> Unit) -> Unit = { lead -> if (displayIntroFunnel) mainNavViewModel.setDisplayIntroFunnel(false) else lead() }
        // a sheet's question before the account's own sign-in signs out too
        val reportName: (String, String) -> Unit = remember(navController) { { name, placeId -> navController.navigate(Route.NameReport(name, placeId)) } }
        CompositionLocalProvider(LocalGuestPaidSignOut provides guestPaidSignOut, LocalReportName provides reportName) { PlanSheetHost(
            enabled = sidecarShell,
            balance = subscriptionBalanceViewModel,
            openCloud = { indexer ->
                val entry = if (indexer) CloudEntry.INDEXER else CloudEntry.AGENTS
                leading { navController.navigate(Route.CloudSetup(entry.name)) }
            },
            openSupport = { leading { selectTopLevelRoute(TopLevelScaffoldRoutes.SUPPORT_CONVERSATION) } },
            openPaygoPage = { leading { navController.navigate(Route.ComputeBalance) { launchSingleTop = true } } },
            signIn = { added, left ->
                GuestConversionSheet(
                    settingsViewModel = settingsViewModel,
                    activityResultSender = activityResultSender,
                    refreshJwt = subscriptionBalanceViewModel.refreshJwt,
                    onAdded = {
                        subscriptionBalanceViewModel.fetchSubscriptionBalance()
                        added()
                    },
                    onDismiss = left,
                )
            },
            switchTab = { burner ->
                leading {
                    selectTopLevelRoute(if (burner) TopLevelScaffoldRoutes.BURNER_CONTAINER else TopLevelScaffoldRoutes.BOT_CONTAINER)
                }
            },
            content = content,
        ) }
    }

    // the compute balance bar under every transfer balance bar, whose tap opens T7 over the screen it stands on
    val computeBar = widgetApp?.computeBar?.shown()

    // The Pro celebration flight clock. Everything under the flight (the nav
    // content and the overlays) sits in one layer that pixelates while a
    // flight is in the air; the flight itself draws above it, sharp.
    val sunglassesFlightSequence by overlayViewModel.sunglassesFlightSequence.collectAsState()
    val proFlightClock = rememberProFlightClock(
        sequence = sunglassesFlightSequence,
        onFinished = { overlayViewModel.finishSunglassesFlight(it) },
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .proFlightPixelation(proFlightClock)
    ) {

    AnimatedContent(
        targetState = displayIntroFunnel,
        label = "intro-main-switch",
        transitionSpec = {
            if (targetState) {
                // Main -> Intro: Intro slides up from bottom and fades in
                (slideInVertically(initialOffsetY = { it }) + fadeIn()) togetherWith
                        // Main fades out (keep it simple to avoid conflicting motion)
                        fadeOut()
            } else {
                // Intro -> Main (closing): Intro slides down and fades out
                fadeIn() togetherWith
                        (slideOutVertically(targetOffsetY = { it }) + fadeOut())
            }
        }
    ) { introIsVisible ->
        if (introIsVisible) {
            IntroNavHost(
                computeBar = computeBar,
                planSheets = planSheets,
                dismiss = {
                    mainNavViewModel.setDisplayIntroFunnel(false)
                },
                subscriptionBalanceViewModel = subscriptionBalanceViewModel,
                meanReliabilityWeight = reliabilityWindow?.meanReliabilityWeight ?: 0.0,
                totalReferralCount = totalReferralCount,
                referralCode = referralCode,
                referralCodeFailed = referralCodeLoad == SectionLoad.Failed,
                retryReferralCode = referralCodeViewModel.retryReferralCode,
                provideControlMode = settingsViewModel.provideControlMode,
                setProvideControlMode = settingsViewModel.setProvideControlMode,
                provideIndicatorColor = settingsViewModel.provideIndicatorColor,
                allowProvideCell = settingsViewModel.allowProvideOnCell.collectAsState().value,
                toggleProvideCell = settingsViewModel.toggleAllowProvideOnCell,
                planViewModel = planViewModel,
                overlayViewModel = overlayViewModel
            )
        } else {

            NestedLinkBottomSheet(
                scaffoldState = nestedLinkScaffoldState,
                link = link,
                connectViewModel = connectViewModel
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(PageBackground)
                    // .padding(top = KitSpace.xxl)
                    // .systemBarsPadding()
                    // .windowInsetsPadding(WindowInsets.systemBars)
                ) {

                    NavigationSuiteScaffold(
                        // The collected flags can lag the effect that shows intro
                        // and then clears its prompt gate. Read that pair's current
                        // values together on the UI thread; collectors above still
                        // schedule recomposition. This tag never changes the UI.
                        modifier = if (postLoginMainNavigationReady(
                            isPro = isPro,
                            isGuest = isGuestNetworkForIntro,
                            guestStatusKnown = guestStatusKnownForIntro,
                            allowPrompt = mainNavViewModel.allowDisplayIntroFunnel.value,
                            introDisplayed = mainNavViewModel.displayIntroFunnel.value,
                        )) Modifier.testTag(POST_LOGIN_MAIN_READY_TAG) else Modifier,
                        containerColor = PageBackground,
                        // the content's color on the black container, as a
                        // Scaffold gives every other screen: the connect
                        // screen's ripples, hover and focus layers draw in it
                        contentColor = MaterialTheme.colorScheme.onBackground,
                        navigationSuiteColors = customColors,
                        layoutType = navSuiteLayoutType,

                        navigationSuiteItems = {
                            // the tabs the app always had are icons alone;
                            // the shell's have their titles (Q-UI-18), which
                            // name them, so the icon says nothing more
                            val titled = navigation.named
                            shell.tabs.forEach { tab ->
                                val screen = tab.route ?: return@forEach
                                item(
                                    icon = {

                                        val iconRes = if (screen == currentTopLevelRoute) {
                                            screen.selectedIcon
                                        } else {
                                            screen.unselectedIcon
                                        }

                                        if (screen.route == Route.Leaderboard) {
                                            Icon(imageVector = Icons.Filled.StackedLineChart, contentDescription = stringResource(id = R.string.leaderboard))
                                        } else {
                                            KitTabMark(
                                                iconRes,
                                                working = tab.working,
                                                contentDescription = if (titled) null else shellTabSpoken(tab, stringResource(id = screen.descriptionId)),
                                                modifier = Modifier.testTag(screen.testTag),
                                                size = navigation.icon,
                                            )
                                        }

                                    },
                                    label = if (titled) {
                                        @Composable {
                                            val name = stringResource(id = screen.descriptionId)
                                            ShellTabName(name, shellTabSpoken(tab, name))
                                        }
                                    } else {
                                        null
                                    },
                                    alwaysShowLabel = true,
                                    badge = { ShellTabBadge(tab) },
                                    selected = screen == currentTopLevelRoute,
                                    onClick = { selectTopLevelRoute(screen) },
                                    colors = navItemColors,
                                    modifier = navigation.tab,
                                )
                            }
                        }
                    ) {

                        // one container in every layout, so the screens keep
                        // their state when the bar becomes a rail: a hairline
                        // beside the rail, a gap above the bar
                        Row(
                            modifier = Modifier.padding(
                                bottom = if (navigationLayout == NavigationLayout.BottomBar) KitSpace.hairline else KitSpace.none
                            )
                        ) {
                            if (navigationLayout == NavigationLayout.Rail) {
                                VerticalDivider(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .fillMaxHeight(),
                                    color = MainBorderBase
                                )
                            }

                            val warns = warnsOnTop(navController, shell.warningId)
                            // a Team and a plan that is paid have no bigger one here
                            val sellsBiggerPlan = !isPro && subscriptionBalanceViewModel.canBuyPro() == true && planViewModel.storePaywall == com.bringyour.sdk.Sdk.StorePaywallSell
                            Column(Modifier.shellLinesTop(shown = shell.updateRequired || deviceClock != null || shell.deviceLimit != null || shell.bar != null || warns)) {
                            // above every tab's content: that the network needs a newer version (decision 1264), and the migration bar (ST1)
                            ShellUpdateLine(shell.updateRequired) { openAppUpdate(navHostContext) }
                            // a wrong clock, named as why nothing connects or syncs
                            DeviceClockSlot(deviceClock)
                            CompositionLocalProvider(LocalSellsBiggerPlan provides sellsBiggerPlan) { ShellLimitLine(shell.deviceLimit) }
                            ShellBarLine(shell.bar) { screenId ->
                                // a plan's offer is no move yet: its page looks for it, as from Storage (ST13)
                                if (shell.bar?.kindId == "offer") navController.navigate(Route.StorageMove(com.bringyour.sdk.Sdk.SidecarStorageMovePlanPro)) { launchSingleTop = true }
                                else navController.openShellScreen(screenId, sidecarShell, once = true)
                            }
                            if (warns) ShellWarningLine(shell.warningId, onCreateCode = setUp) { navController.navigate(Route.OtherDevices) { launchSingleTop = true } }
                            planSheets {
                            val computeBarPlace = computeBar?.let { bar ->
                                ComputeBarPlace(bar) { navController.navigate(Route.ComputeBalance) { launchSingleTop = true } }
                            }
                            CompositionLocalProvider(LocalGuestPaidSignOut provides guestPaidSignOut, LocalComputeBar provides computeBarPlace, LocalSellsBiggerPlan provides sellsBiggerPlan, LocalAddSignIn provides addSignIn, LocalSetUp provides setUp, LocalWaiting provides waiting, LocalRestoreExport provides restoreExport, LocalLostKeys provides lostKeys, LocalTeamPlan provides teamPlan, LocalSignOutLinks provides signOutLinks, LocalTakeout provides openTakeout, LocalDeviceClockSaid provides (deviceClock != null), LocalSignedOutStorage provides signedOutStorage, LocalPendingApprovals provides openPendingApprovals) {
                            SignOutQuestionHost()
                            MainNavContent(
                                settingsViewModel = settingsViewModel,
                                planViewModel = planViewModel,
                                overlayViewModel = overlayViewModel,
                                navController = navController,
                                earningsViewModel = earningsViewModel,
                                connectViewModel = connectViewModel,
                                locationsListViewModel = locationsListViewModel,
                                activityResultSender = activityResultSender,
                                subscriptionBalanceViewModel = subscriptionBalanceViewModel,
                                referralCodeViewModel = referralCodeViewModel,
                                bundleStore = bundleStore,
                                reliabilityWindow = reliabilityWindow,
                                totalReferralCount = totalReferralCount,
                                isPro = isPro,
                                connectActionsSheetState = connectActionsSheetState,
                                // the Protocol card's "Claim on Earnings": Earnings at its Top 200 tile
                                openEarningsTop200 = {
                                    earningsViewModel.requestTop200Focus()
                                    selectTopLevelRoute(TopLevelScaffoldRoutes.ACCOUNT_CONTAINER)
                                    // the account stack it restores may already end on Earnings:
                                    // that one shows the tile, rather than a second on top of it
                                    navController.navigate(Route.Earnings) {
                                        launchSingleTop = true
                                    }
                                },
                                // the Top 200 tile's "See the Protocol leaderboard"
                                openProtocolLeaderboard = {
                                    mainNavViewModel.requestProtocolTab()
                                    if (sidecarShell) {
                                        // in the shell, Account › Leaderboard (A2)
                                        selectTopLevelRoute(TopLevelScaffoldRoutes.ACCOUNT_CONTAINER)
                                        navController.navigate(Route.AccountLeaderboard) {
                                            launchSingleTop = true
                                        }
                                    } else {
                                        selectTopLevelRoute(TopLevelScaffoldRoutes.LEADERBOARD)
                                    }
                                },
                                protocolTabRequested = mainNavViewModel.protocolTabRequested.collectAsState().value,
                                consumeProtocolTabRequest = mainNavViewModel.consumeProtocolTabRequest,
                                shell = shell,
                                openFeedbackSurvey = openFeedbackSurvey,
                                // the support channel: the conversation in the shell
                                openSupport = {
                                    if (sidecarShell) {
                                        selectTopLevelRoute(TopLevelScaffoldRoutes.SUPPORT_CONVERSATION)
                                    } else {
                                        openFeedbackSurvey()
                                    }
                                },
                                openTeamAsk = openTeamAsk,
                            )
                            }
                            }
                            }
                        }
                    }
                }
            }
        }
    }

    WelcomeAnimatedMainOverlay(
        animateIn = animateIn,
    )

    FullScreenOverlay(
        overlayViewModel,
        referralCode = referralCode,
        planUpgradeConfirmed = hasActiveSubscription,
        planAccountName = planAccountName,
        referralCelebrationJoined = pendingReferralCelebration?.joined ?: 1L,
        onReferralCelebrationDismissed = {
            referralCodeViewModel.clearCelebration()
        },
        proFlightClock = proFlightClock,
    )

    } // pixelation layer

    // the Pro celebration flight, above every overlay, sharp
    ProSunglassesFlight(clock = proFlightClock)

    /**
     * The crypto invoice of the flavors that sell outside a store, above the
     * screen that opened it, so leaving that screen doesn't end a payment
     * (src/cryptoPay; nothing on Play). A paid invoice does what a card
     * purchase does once it is done: the server confirms and the overlay
     * celebrates (purchaseConfirmedSequence), and the surface that sold it
     * closes -- the intro funnel, or Get Pro if it is still the screen shown.
     * The host starts the confirmation (confirmPurchase) the moment the
     * invoice is paid. A paid invoice with a refund code first stays on the
     * sheet as its paid confirmation, which shows the code: the celebration
     * and onPaid wait for its Done.
     */
    CryptoInvoiceHost(
        subscriptionBalanceViewModel = subscriptionBalanceViewModel,
        planViewModel = planViewModel,
        onPaid = {
            if (mainNavViewModel.displayIntroFunnel.value) {
                mainNavViewModel.setDisplayIntroFunnel(false)
            } else if (navController.currentDestination?.hasRoute<Route.Upgrade>() == true) {
                navController.popBackStack()
            }
        },
    )

    /**
     * Referral celebrations: the first referral gets the full-screen crowning
     * overlay; later ones get a passing gold toast. Detected by the referral
     * poll against the per-network celebrated baseline.
     */
    LaunchedEffect(pendingReferralCelebration) {
        val celebration = pendingReferralCelebration ?: return@LaunchedEffect
        if (celebration.isFirst) {
            overlayViewModel.launch(OverlayMode.ReferralCelebration)
        } else {
            // let the toast play, then clear it
            delay(5000)
            referralCodeViewModel.clearCelebration()
        }
    }

    // keep the last toast content mounted so the exit animation has text
    var lastToastCelebration by remember {
        mutableStateOf<ReferralCelebration?>(null)
    }
    pendingReferralCelebration?.let { celebration ->
        if (!celebration.isFirst) {
            lastToastCelebration = celebration
        }
    }

    lastToastCelebration?.let { celebration ->
        ReferralRoyalToast(
            visible = pendingReferralCelebration != null && pendingReferralCelebration?.isFirst == false,
            text = pluralStringResource(
                id = R.plurals.referral_toast_joined,
                count = celebration.joined.toInt(),
                celebration.joined.toInt(),
                LocalReferralTerms.current.bonusGibPerDay
            ),
            onClick = {
                referralCodeViewModel.clearCelebration()
                navController.navigate(Route.Referrals)
            },
        )
    }

}

@Composable
internal fun IntroNavHost(
    dismiss: () -> Unit,
    meanReliabilityWeight: Double,
    totalReferralCount: Long,
    referralCode: String,
    referralCodeFailed: Boolean = false,
    retryReferralCode: () -> Unit = {},
    provideControlMode: ProvideControlMode,
    setProvideControlMode: (ProvideControlMode) -> Unit,
    provideIndicatorColor: Color,
    allowProvideCell: Boolean,
    toggleProvideCell: () -> Unit,
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    planViewModel: PlanViewModel,
    overlayViewModel: OverlayViewModel,
    // the compute balance bar under the transfer balance's, null for none, and the sheets that its page buys on
    computeBar: ComputeBarUi? = null,
    planSheets: @Composable (@Composable () -> Unit) -> Unit = { it() },
) {

    val introNavController = rememberNavController()

    // the connector mark that flies from page 1's route line into the header
    val introConnector = remember { IntroConnectorState() }
    val introEntry by introNavController.currentBackStackEntryAsState()
    LaunchedEffect(introEntry) {
        val route = introEntry?.destination?.route ?: return@LaunchedEffect
        introConnector.inHeader = !route.contains(IntroRoute.IntroductionInitial.serializer().descriptor.serialName)
    }

    // The onboarding plan data: the tier, the welcome offer and the experiment
    // variant. The final offer page is reached by everyone who is not in the
    // in-app holdout -- Skip from any earlier page lands there once, and its
    // free-plan link is the only way out (mmm/onboarding/PLAN.md).
    val priceTier by subscriptionBalanceViewModel.priceTier.collectAsState()
    val onboardingOffer by subscriptionBalanceViewModel.onboardingOffer.collectAsState()
    val experiments by subscriptionBalanceViewModel.experiments.collectAsState()
    // the onboarding's welcome offer decision (Sdk.welcomeOfferShows, the plan
    // step's as well): no offer page for the in-app holdout, nor where the
    // store cannot sell Pro (StorePaywallNotice), and the flow ends without it
    val offerVariant = experiments?.variantForSurface(com.bringyour.sdk.Sdk.ExperimentSurfaceOfferInApp) ?: ""
    val noOfferPage = !com.bringyour.sdk.Sdk.welcomeOfferShows(
        offerVariant,
        planViewModel.storePaywall == com.bringyour.sdk.Sdk.StorePaywallSell,
    )
    val introSteps = remember { IntroStepTimer() }
    val skipToOffer: () -> Unit = {
        val current = introEntry?.destination?.route ?: ""
        when (com.bringyour.network.ui.introduction.IntroSkip.decide(current, noOfferPage)) {
            com.bringyour.network.ui.introduction.IntroSkip.Action.DISMISS -> {
                introSteps.skipped(current)
                dismiss()
            }
            com.bringyour.network.ui.introduction.IntroSkip.Action.GO_TO_OFFER -> {
                introSteps.skipped(current)
                introNavController.navigate(IntroRoute.IntroductionOffer)
            }
        }
    }
    // one shown / completed event per page, timed from when it appeared
    LaunchedEffect(introEntry) {
        val route = introEntry?.destination?.route ?: return@LaunchedEffect
        introSteps.shown(route)
    }

    CompositionLocalProvider(LocalIntroConnector provides introConnector) {
    Box(modifier = Modifier.fillMaxSize()) {

    NavHost(
        navController = introNavController,
        startDestination = IntroRoute.IntroductionInitial,
    ) {

        composable<IntroRoute.IntroductionInitial> {
            IntroductionInitial(
                navController = introNavController,
                dismiss = skipToOffer,
                planViewModel = planViewModel,
                subscriptionBalanceViewModel = subscriptionBalanceViewModel,
                onStripePaymentSuccess = {
                    subscriptionBalanceViewModel.confirmPurchase()
                    dismiss()
                },
                onRedeemTransferBalanceCodeSuccess = {
                    // the sheet confirmed what the code added: data, or a gift
                    // code's year of Pro. The redeem is committed when the server
                    // answers, so one balance read shows either, Pro included (it
                    // refreshes the token when Pro changes); then finish the intro.
                    // The purchase overlay and its confirmation poll are for payments.
                    subscriptionBalanceViewModel.fetchSubscriptionBalance()
                    dismiss()
                },
            )
        }

        composable<IntroRoute.IntroductionUsageBar> {
            val place = computeBar?.let { bar ->
                ComputeBarPlace(bar) { introNavController.navigate(IntroRoute.IntroductionComputeBalance) { launchSingleTop = true } }
            }
            CompositionLocalProvider(LocalComputeBar provides place) {
                IntroductionUsageBar(
                    navController = introNavController,
                    dismiss = skipToOffer,
                    usedBytes = subscriptionBalanceViewModel.usedBalanceByteCount,
                    pendingBytes = subscriptionBalanceViewModel.pendingBalanceByteCount,
                    availableBytes = subscriptionBalanceViewModel.availableBalanceByteCount.collectAsState().value,
                    meanReliabilityWeight = meanReliabilityWeight,
                    totalReferrals = totalReferralCount,
                    dailyByteCount = subscriptionBalanceViewModel.startBalanceByteCount.collectAsState().value
                )
            }
        }

        // T7 over the usage step, which is there again behind it
        composable<IntroRoute.IntroductionComputeBalance> {
            if (computeBar != null) {
                planSheets { BalanceScreen(onBack = { introNavController.popBackStack() }) }
            } else {
                // the shell closed
                LaunchedEffect(introNavController) { introNavController.popBackStack() }
            }
        }

        composable<IntroRoute.IntroductionSettings> {
            IntroductionSettings(
                navController = introNavController,
                dismiss = skipToOffer,
                provideControlMode = provideControlMode,
                setProvideControlMode = setProvideControlMode,
                provideIndicatorColor = provideIndicatorColor,
                allowProvideCell = allowProvideCell,
                toggleProvideCell = toggleProvideCell
            )
        }

        composable<IntroRoute.IntroductionReferral> {
            IntroductionReferral(
                navController = introNavController,
                dismiss = skipToOffer,
                totalReferrals = totalReferralCount,
                referralCode = referralCode,
                referralCodeFailed = referralCodeFailed,
                retryReferralCode = retryReferralCode,
            )
        }

        composable<IntroRoute.IntroductionQuickConnect> {
            IntroductionQuickConnect(
                navController = introNavController,
                dismiss = skipToOffer,
                // the closing button continues to the offer page; the holdout,
                // and where the store cannot sell, leave here
                next = {
                    introSteps.completed(IntroRoute.IntroductionQuickConnect.serializer().descriptor.serialName)
                    if (noOfferPage) dismiss() else introNavController.navigate(IntroRoute.IntroductionOffer)
                }
            )
        }

        composable<IntroRoute.IntroductionOffer> {
            val presentation = rememberPlanPresentation(planViewModel, priceTier, onboardingOffer)
            val purchaser = rememberPlanPurchaser(
                planViewModel = planViewModel,
                subscriptionBalanceViewModel = subscriptionBalanceViewModel,
                onPurchaseSuccess = {
                    // the overlay follows the server's confirmation (purchaseConfirmedSequence)
                    subscriptionBalanceViewModel.confirmPurchase()
                    dismiss()
                },
            )
            IntroductionOffer(
                presentation = presentation,
                experiment = subscriptionBalanceViewModel.offerExperiment,
                store = purchaser.store,
                upgradeInProgress = planViewModel.inProgress,
                startTrial = {
                    purchaser.purchase(PlanType.YEARLY, presentation)
                },
                payNow = { purchaser.payNow(presentation) },
                dismiss = dismiss,
                onBack = { introNavController.popBackStack() },
                // the yearly (offer) card alone: a coin buys it too
                methodSlot = rememberPlanMethodSlot(
                    presentation = presentation,
                    subscriptionBalanceViewModel = subscriptionBalanceViewModel,
                    selectedPlan = PlanType.YEARLY,
                    setSelectedPlan = {},
                ),
                // the trial the yearly purchase starts with: on Play none for an
                // account that already had one
                freeTrialDays = planViewModel.yearlyTrialDays(presentation.offer?.playOfferTag),
                trialNoteKey = planViewModel.trialNoteKey,
                skipTrialButton = planViewModel::skipTrialButton,
            )
        }

    }

    FloatingIntroConnector(introConnector)

    }
    }

}

/** Whether the warning's line stands over the page that is open: Storage and, where a code helps, Burner's home. What they open has it no more. */
@Composable
private fun warnsOnTop(navController: NavHostController, warningId: String): Boolean {
    if (warningId.isEmpty()) return false
    val shown = navController.currentBackStackEntryAsState().value?.destination ?: return false
    return shown.hasRoute<Route.Storage>() || warningId == com.bringyour.sdk.Sdk.SidecarShellWarningOnlyDevice && shown.hasRoute<Route.BurnerHome>()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainNavContent(
    earningsViewModel: EarningsViewModel,
    settingsViewModel: SettingsViewModel,
    planViewModel: PlanViewModel,
    overlayViewModel: OverlayViewModel,
    navController: NavHostController,
    connectViewModel: ConnectViewModel,
    locationsListViewModel: LocationsListViewModel,
    activityResultSender: ActivityResultSender?,
    subscriptionBalanceViewModel: SubscriptionBalanceViewModel,
    referralCodeViewModel: ReferralCodeViewModel,
    bundleStore: BundleStore?,
    reliabilityWindow: NetworkReliabilityReading?,
    totalReferralCount: Long,
    isPro: Boolean,
    connectActionsSheetState: ConnectDrawerState,
    openEarningsTop200: () -> Unit = {},
    openProtocolLeaderboard: () -> Unit = {},
    protocolTabRequested: Boolean = false,
    consumeProtocolTabRequest: () -> Unit = {},
    // which of the sidecar's rows Account and Settings show, and whether its screens open
    shell: ShellUi = ShellUi.CLOSED,
    // the feedback survey, which reaches support while its conversation is not open
    openFeedbackSurvey: () -> Unit = {},
    // the support channel, which a Team's plan leads to
    openSupport: () -> Unit = {},
    // a Team's page on which this device asks to be let in (TM2)
    openTeamAsk: () -> Unit = {},
    accountViewModel: AccountViewModel = hiltViewModel<AccountViewModel>(),
    profileViewModel: ProfileViewModel = hiltViewModel<ProfileViewModel>(),
    accountPointsViewModel: AccountPointsViewModel = hiltViewModel<AccountPointsViewModel>(),
    // the shell's Compute balance row's amount (T7); it reads nothing until
    // the row shows, which it does only in the shell
    computeBalanceViewModel: ComputeBalanceViewModel = hiltViewModel<ComputeBalanceViewModel>(),
) {
    val sidecarShell = shell.open
    val isGuestNetwork by subscriptionBalanceViewModel.isGuestNetwork.collectAsState()
    LaunchedEffect(isGuestNetwork) {
        accountViewModel.setGuestNetwork(isGuestNetwork)
    }
    // a refreshed guest is a guest only once the balance has loaded
    val guestStatusKnown by subscriptionBalanceViewModel.guestStatusKnown.collectAsState()

    val localDensityCurrent = LocalDensity.current
    val canvasSizePx =
        with(localDensityCurrent) { connectViewModel.canvasSize.times(0.4f).toPx() }


    LaunchedEffect(Unit) {
        connectViewModel.initSuccessPoints(canvasSizePx)
    }

    LifecycleResumeEffect(Unit) {
        connectViewModel.update()

        onPauseOrDispose {
        }
    }

    // the location picker open as a dialog beside the connect panes, and its
    // list's scroll position: above the screens, so a fold or a resize carries
    // both between the dialog and the picker's own screen
    var locationPickerOpen by rememberSaveable { mutableStateOf(false) }
    val locationListPosition = rememberLocationListPosition()

    // Account at medium width and up is a list-detail layout: the account list
    // stays at the start and the chosen screen opens beside it. The list lives
    // outside the NavHost, so choosing a screen moves only the detail.
    val windowLayout = LocalWindowLayout.current
    val backStack by navController.currentBackStack.collectAsState()
    val accountListDetail = windowLayout.isMediumWidthOrWider &&
        backStack.lastOrNull()?.destination?.hierarchy?.any { it.hasRoute<Route.AccountContainer>() } == true
    // the screen chosen from the list: the one right above the account root
    val accountRootIndex = backStack.indexOfLast { it.destination.hasRoute<Route.Account>() }
    val chosenAccountRoute = if (accountRootIndex < 0) null else {
        backStack.getOrNull(accountRootIndex + 1)?.destination?.route?.let { Route.fromString(it) }
    }
    // above the list's two homes (the start pane, the account destination), so
    // a resize keeps its scroll and an open redeem sheet
    val accountScrollState = rememberScrollState()
    var accountRedeemSheetOpen by rememberSaveable { mutableStateOf(false) }
    // Account's list and the page behind its first row, which the sdk decides (UI-87): in the shell alone
    val accountRowsViewModel: AccountRowsViewModel? = if (sidecarShell) hiltViewModel() else null
    // somebody's claim on the network's name stands above the first row (N4)
    val nameNotices: NameNoticeViewModel = hiltViewModel()
    val accountScreen: @Composable (navigate: (Route) -> Unit) -> Unit = { navigate ->
        AccountScreen(
            navController,
            accountViewModel,
            totalAccountPoints = accountPointsViewModel.totalAccountPoints.collectAsState().value,
            accountPointsLoaded = accountPointsViewModel.pointsLoaded.collectAsState().value,
            accountPointsFailed = accountPointsViewModel.pointsLoad.collectAsState().value == SectionLoad.Failed,
            retryAccountPoints = { accountPointsViewModel.fetchAccountPoints() },
            planViewModel = planViewModel,
            subscriptionBalanceViewModel = subscriptionBalanceViewModel,
            overlayViewModel = overlayViewModel,
            totalReferrals = totalReferralCount,
            meanReliabilityWeight = reliabilityWindow?.meanReliabilityWeight ?: 0.0,
            isPro = isPro,
            navigate = navigate,
            chosenRoute = if (accountListDetail) chosenAccountRoute else null,
            scrollState = accountScrollState,
            isPresentingRedeemTransferBalanceSheet = accountRedeemSheetOpen,
            setPresentingRedeemTransferBalanceSheet = { accountRedeemSheetOpen = it },
            sidecarRows = if (accountRowsViewModel != null) {
                AccountSidecarRowsState(
                    rows = { accountRowsViewModel.shown() },
                    computeBalance = computeBalanceRowValue(computeBalanceViewModel.model.state),
                    setComputeBalanceShown = computeBalanceViewModel::setVisible,
                )
            } else {
                null
            },
            nameNotice = nameNotices.page.shown()?.notice,
        )
    }

    // where the account panes sit in the window, to split them at a fold
    var paneRowInWindow by remember { mutableStateOf(Rect.Zero) }
    val density = LocalDensity.current
    val listOnLeft = LocalLayoutDirection.current == LayoutDirection.Ltr
    val paneRowWidth = paneRowInWindow.width / density.density
    val accountListWidth = sidePaneWidth(
        split = sideBySideSplit(
            containerStart = paneRowInWindow.left / density.density,
            width = paneRowWidth,
            fold = windowLayout.hinge,
            sidePaneOnLeft = listOnLeft,
        ),
        width = paneRowWidth,
        sidePaneOnLeft = listOnLeft,
    ).dp

    Row(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { paneRowInWindow = it.boundsInWindow() }
    ) {

        if (accountListDetail) {
            Box(modifier = Modifier.width(accountListWidth.coerceAtLeast(0.dp))) {
                // a choice replaces the screen beside the list instead of
                // stacking on it
                accountScreen { route ->
                    navController.navigate(route) {
                        popUpTo(Route.Account) { inclusive = false }
                        launchSingleTop = true
                    }
                }
            }
            VerticalDivider(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight(),
                color = MainBorderBase
            )
        }

        // Burner's home, and its open list of mail, beside the screen they open
        BurnerStartPanes(
            navController = navController,
            rowWidthDp = paneRowWidth,
            sideWidth = accountListWidth,
        )

        if (sidecarShell) HumanInputPrompt()
        if (sidecarShell) StorageJoinFirstSheet(opens = shell.opensStorageJoin)

        NavHost(
            navController = navController,
            startDestination = Route.ConnectContainer,
            modifier = Modifier.weight(1f),
        ) {

            navigation<Route.ConnectContainer>(
                startDestination = Route.Connect,
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None }
            ) {
                composable<Route.Connect> {
                    // the referral toast (MainNavHostContent) shows for every
                    // celebration but the first
                    val pendingReferralCelebration by referralCodeViewModel.pendingCelebration.collectAsState()
                    ConnectScreen(
                        connectViewModel,
                        overlayViewModel,
                        locationsListViewModel,
                        navController,
                        subscriptionBalanceViewModel,
                        planViewModel,
                        bundleStore,
                        meanReliabilityWeight = reliabilityWindow?.meanReliabilityWeight ?: 0.0,
                        totalReferrals = totalReferralCount,
                        isPro = isPro,
                        connectActionsSheetState = connectActionsSheetState,
                        referralToastVisible = pendingReferralCelebration?.isFirst == false,
                        locationPickerOpen = locationPickerOpen,
                        setLocationPickerOpen = { locationPickerOpen = it },
                        locationListPosition = locationListPosition,
                    )
                }

                composable<Route.BrowseLocations>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    // unfolded or widened onto the connect panes: the picker
                    // continues as their location dialog, search and scroll kept
                    if (connectArrangementFor(windowLayout.widthDp, windowLayout.heightDp, windowLayout.fold) != ConnectArrangement.Drawer) {
                        LaunchedEffect(Unit) {
                            locationPickerOpen = true
                            navController.popBackStack(Route.BrowseLocations, inclusive = true)
                        }
                    }
                    BrowseLocationsScreen(
                        navController = navController,
                        connectViewModel = connectViewModel,
                        locationsListViewModel = locationsListViewModel,
                        connectActionsSheetState = connectActionsSheetState,
                        listPosition = locationListPosition,
                    )
                }

                composable<Route.ContractStats>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { backStackEntry ->
                    val route: Route.ContractStats = backStackEntry.toRoute()
                    ContractStatsScreen(
                        navController = navController,
                        provider = route.provider,
                    )
                }

                composable<Route.SplitRules>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    SplitRulesScreen(
                        navController = navController,
                    )
                }

                composable<Route.AppSplitRules>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    AppSplitRulesScreen(
                        navController = navController,
                    )
                }

                composable<Route.DnsSettings>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    DnsSettingsScreen(
                        navController = navController,
                    )
                }

                composable<Route.TransportSettings>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { backStackEntry ->
                    val route: Route.TransportSettings = backStackEntry.toRoute()
                    TransportSettingsScreen(
                        navController = navController,
                        kind = if (route.provider) TransportSettingsKind.PROVIDER else TransportSettingsKind.CLIENT,
                    )
                }

                composable<Route.ProviderLocations>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    ProviderLocationsScreen(
                        navController = navController,
                        getLocationColor = locationsListViewModel.getLocationColor,
                        getLocationDataColor = locationsListViewModel.getLocationDataColor,
                        mockLocationSection = {
                            MockLocationSection(navController = navController)
                        },
                        // Stay on this exit reconnects to the one provider, through the
                        // same connect gate as a location pick, and returns to the grid
                        onStayOnExit = { location ->
                            connectViewModel.connect(location)
                            navController.popBackStack()
                        },
                    )
                }

                composable<Route.MockLocationGuide>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    MockLocationGuideScreen(
                        navController = navController,
                    )
                }
            }

            composable<Route.Support>(
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None }
            ) {
                FeedbackScreen(
                    overlayViewModel = overlayViewModel,
                    bundleStore = bundleStore
                )
            }

            composable<Route.Leaderboard>(
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None }
            ) {
                LeaderboardScreen(
                    onOpenEarnings = openEarningsTop200,
                    protocolTabRequested = protocolTabRequested,
                    onProtocolTabShown = consumeProtocolTabRequest,
                )
            }

            // the five-tab shell's Burner, Bot and Support tabs.
            // Always in the graph, so a gate that closes under them never
            // leaves the back stack on a screen the graph lacks; reached only
            // from the shell's tab bar
            navigation<Route.BurnerContainer>(
                startDestination = Route.BurnerHome,
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None }
            ) {
                // the home and every screen it opens (ui/burner/BurnerNavGraph.kt)
                burnerScreens(navController)
            }

            navigation<Route.BotContainer>(
                startDestination = Route.BotHome,
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None }
            ) {
                botRunScreens(navController, openPrivacy = if (sidecarShell) ({ navController.navigate(Route.Privacy) }) else null)
                composable<Route.BotModels>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    // the task of the page that opened it: the composer's, or the row of Settings > Models
                    val from = rememberSaveable {
                        navController.previousBackStackEntry?.savedStateHandle?.get<String>("picker_task").orEmpty()
                    }
                    // an open harness' offer is held here alone: never a route, and never a pick
                    var offer by remember { mutableStateOf<String?>(null) }
                    val widgetApp = LocalContext.current.applicationContext as? com.bringyour.network.MainApplication
                    PickerScreen(
                        target = remember(from) { PickerTarget(task = from) },
                        onBack = { navController.popBackStack() },
                        routes = PickerRoutes(
                            settings = { navController.navigate(Route.BotModelSettings) },
                            plans = if (sidecarShell) ({ navController.navigate(Route.Plans) }) else null,
                            key = if (sidecarShell) navController::openProviderKey else null,
                            providers = if (sidecarShell) ({ widgetApp?.providerInbox?.show(null) }) else null,
                            computers = if (sidecarShell) ({ navController.navigate(BotHarnessesRoute()) }) else null,
                            tiers = { navController.navigate(Route.BotModelTiers) },
                            session = { offer = it },
                        ),
                        onTask = { navController.previousBackStackEntry?.savedStateHandle?.set("picker_task", it) },
                    )
                    offer?.let { AttachedTask(it) { offer = null } }
                }
                composable<Route.BotModelSettings>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { entry ->
                    ModelSettingsScreen(
                        onBack = { navController.popBackStack() },
                        openPicker = { task ->
                            entry.savedStateHandle["picker_task"] = task
                            navController.navigate(Route.BotModels)
                        },
                        openTiers = { navController.navigate(Route.BotModelTiers) },
                        openPlans = if (sidecarShell) ({ navController.navigate(Route.Plans) }) else null,
                        openTuning = { navController.navigate(Route.BotTuning) },
                        openReviewer = { navController.navigate(BotProgramsPage.Reviewer()) },
                    )
                }
                composable<Route.BotModelTiers>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { TiersScreen(onBack = { navController.popBackStack() }) }
                composable<Route.BotTuning>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    TuningScreen(
                        onBack = { navController.popBackStack() },
                        openSupport = if (sidecarShell) ({ navController.navigate(Route.SupportConversation) }) else null,
                    )
                }
                composable<Route.BotBalance>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    if (sidecarShell) {
                        BalanceScreen(
                            onBack = { navController.popBackStack() },
                            openStorage = { navController.navigate(Route.Storage) },
                            storageLinks = navController.storageLinks(),
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                botAgentsScreens(navController)
                botSessionsScreens(navController)
                botLeftOpenScreens(navController, openPrivacy = if (sidecarShell) ({ navController.navigate(Route.Privacy) }) else null)
            }

            composable<Route.SupportConversation>(
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None }
            ) { entry ->
                SupportRoute(entry.savedStateHandle, openRate = openFeedbackSurvey)
            }

            composable<Route.GuestConversion> {
                // an email or phone added before, whose code was never entered: its
                // code, not the choice of a sign-in again. null while it is read
                var codeUserAuth by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(Unit) {
                    codeUserAuth = subscriptionBalanceViewModel.guestSignInCodeUserAuth(accountViewModel.sdkNetworkUser())
                }
                val readCodeUserAuth = codeUserAuth ?: return@composable
                GuestConversionSheet(
                    codeUserAuth = readCodeUserAuth,
                    settingsViewModel = settingsViewModel,
                    activityResultSender = activityResultSender,
                    refreshJwt = subscriptionBalanceViewModel.refreshJwt,
                    onAdded = {
                        // the server stops reporting a guest once the method exists
                        subscriptionBalanceViewModel.fetchSubscriptionBalance()
                        navController.popBackStack()
                    },
                    onDismiss = { navController.popBackStack() }
                )
            }

            composable<Route.SetUp>(
                enterTransition = NavigationAnimations.enterTransition(),
                exitTransition = NavigationAnimations.exitTransition(),
                popEnterTransition = NavigationAnimations.popEnterTransition(),
                popExitTransition = NavigationAnimations.popExitTransition()
            ) {
                if (sidecarShell) {
                    SetUpScreen(
                        viewModel = hiltViewModel(),
                        onRestore = { navController.navigate(Route.RestoreExport) { launchSingleTop = true } },
                        onBack = { navController.popBackStack() },
                    )
                } else {
                    LaunchedEffect(navController) { navController.popBackStack() }
                }
            }

            composable<Route.RestoreExport>(
                enterTransition = NavigationAnimations.enterTransition(),
                exitTransition = NavigationAnimations.exitTransition(),
                popEnterTransition = NavigationAnimations.popEnterTransition(),
                popExitTransition = NavigationAnimations.popExitTransition()
            ) {
                if (sidecarShell) {
                    RestoreScreen(
                        viewModel = hiltViewModel(),
                        // over this page, which is there again until the code is made
                        onNewCode = { navController.navigate(Route.SetUp) { launchSingleTop = true } },
                        onBack = { navController.popBackStack() },
                    )
                } else {
                    LaunchedEffect(navController) { navController.popBackStack() }
                }
            }

            composable<Route.Waiting>(
                enterTransition = NavigationAnimations.enterTransition(),
                exitTransition = NavigationAnimations.exitTransition(),
                popEnterTransition = NavigationAnimations.popEnterTransition(),
                popExitTransition = NavigationAnimations.popExitTransition()
            ) {
                if (sidecarShell) {
                    WaitingScreen(
                        viewModel = hiltViewModel(),
                        onTakeBack = { navController.navigate(Route.TakeBack()) { launchSingleTop = true } },
                        onAsk = openTeamAsk,
                        onBack = { navController.popBackStack() },
                    )
                } else {
                    LaunchedEffect(navController) { navController.popBackStack() }
                }
            }

            composable<Route.LostKeys>(
                enterTransition = NavigationAnimations.enterTransition(),
                exitTransition = NavigationAnimations.exitTransition(),
                popEnterTransition = NavigationAnimations.popEnterTransition(),
                popExitTransition = NavigationAnimations.popExitTransition()
            ) {
                if (sidecarShell) {
                    LostKeysScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack() })
                } else {
                    LaunchedEffect(navController) { navController.popBackStack() }
                }
            }

            composable<Route.TakeBack>(
                enterTransition = NavigationAnimations.enterTransition(),
                exitTransition = NavigationAnimations.exitTransition(),
                popEnterTransition = NavigationAnimations.popEnterTransition(),
                popExitTransition = NavigationAnimations.popExitTransition()
            ) {
                if (sidecarShell) {
                    TakeBackScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack() })
                } else {
                    LaunchedEffect(navController) { navController.popBackStack() }
                }
            }

            composable<Route.Upgrade>(
                enterTransition = NavigationAnimations.enterTransition(),
                exitTransition = NavigationAnimations.exitTransition(),
                popEnterTransition = NavigationAnimations.popEnterTransition(),
                popExitTransition = NavigationAnimations.popExitTransition()
            ) { backStackEntry ->
                val guestCanPay by subscriptionBalanceViewModel.guestCanPay.collectAsState()
                // whether the network is a guest is still being read: the plans
                // show and sell meanwhile, and the answer is asked for now, as is
                // whether the server takes a guest's payment
                LaunchedEffect(backStackEntry) {
                    if (!guestStatusKnown || (isGuestNetwork && !guestCanPay)) {
                        subscriptionBalanceViewModel.refreshSubscriptionBalance()
                    }
                }
                // every upgrade entry lands here; a guest network pays first and adds
                // a sign-in after (GuestPaidSignInAlert). Where the server refuses its
                // payment it adds the sign-in first, unless the answer that says so
                // arrives while it is paying
                when (GuestAccount.upgradeEntry(isGuest = isGuestNetwork, guestCanPay = guestCanPay, purchaseInProgress = planViewModel.inProgress)) {
                    UpgradeEntry.AddSignInMethod -> {
                        GuestConversionSheet(
                            settingsViewModel = settingsViewModel,
                            activityResultSender = activityResultSender,
                            refreshJwt = subscriptionBalanceViewModel.refreshJwt,
                            onAdded = { subscriptionBalanceViewModel.fetchSubscriptionBalance() },
                            onDismiss = { navController.popBackStack() }
                        )
                        return@composable
                    }
                    UpgradeEntry.Checkout -> Unit
                }
                // the paywall impression, once per entry, from where its opener
                // said (navigateToUpgrade); only once the plans show, not over
                // the guest's add-sign-in sheet
                LaunchedEffect(backStackEntry) {
                    val state = backStackEntry.savedStateHandle
                    if (state.get<Boolean>(UPGRADE_PAYWALL_SHOWN) != true) {
                        state[UPGRADE_PAYWALL_SHOWN] = true
                        com.bringyour.network.analytics.ClientEvents.paywallShown(
                            entryPoint = state.get<String>(UPGRADE_ENTRY_POINT) ?: com.bringyour.sdk.Sdk.PaywallEntryPointOther,
                            feature = state.get<String>(UPGRADE_FEATURE) ?: "",
                            offer = subscriptionBalanceViewModel.onboardingOffer.value?.isRedeemable == true,
                        )
                    }
                }
                // a free plan out of data, or nearly (the low-data banner's Get
                // Pro): Pro first, with the welcome offer, issued now for a
                // network never issued one (owner D2), else the regular trial
                val outOfDataFree = !isPro &&
                    backStackEntry.savedStateHandle.get<String>(UPGRADE_ENTRY_POINT) == com.bringyour.sdk.Sdk.PaywallEntryPointOutOfData
                // the out-of-data moment alone sends upsell.out_of_data.*: never
                // the low-data banner's opening (parity P1)
                val outOfDataMoment = outOfDataFree &&
                    backStackEntry.savedStateHandle.get<Boolean>(UPGRADE_OPENED_BY_LOW_DATA) != true
                val outOfDataOffer = {
                    com.bringyour.network.ui.upgrade.outOfDataFreeOffer(
                        subscriptionBalanceViewModel.onboardingOffer.value?.isRedeemable == true
                    )
                }
                LaunchedEffect(backStackEntry, outOfDataFree) {
                    val state = backStackEntry.savedStateHandle
                    if (outOfDataFree && state.get<Boolean>(UPGRADE_OUT_OF_DATA_SHOWN) != true) {
                        state[UPGRADE_OUT_OF_DATA_SHOWN] = true
                        subscriptionBalanceViewModel.issueOutOfDataOffer(isPro = false) {
                            if (outOfDataMoment) {
                                com.bringyour.network.analytics.ClientEvents.upsellOutOfDataShown(
                                    com.bringyour.network.analytics.ClientEvents.UPSELL_PLAN_FREE,
                                    outOfDataOffer(),
                                )
                            }
                        }
                    }
                }
                val outOfDataTapped: (() -> Unit)? = if (outOfDataMoment) {
                    {
                        com.bringyour.network.analytics.ClientEvents.upsellOutOfDataTapped(
                            com.bringyour.network.analytics.ClientEvents.UPSELL_PLAN_FREE,
                            outOfDataOffer(),
                        )
                    }
                } else {
                    null
                }
                // opened by a blocked start connect: the header leads with when the
                // free data refreshes and offers Wait for refresh, which closes it
                val openedByBalanceBlock =
                    backStackEntry.savedStateHandle.get<Boolean>(UPGRADE_OPENED_BY_BALANCE_BLOCK) == true
                val waitForRefresh: (() -> Unit)? =
                    if (upgradeShowsFreeRefresh(openedByBalanceBlock, if (isPro) Plan.Supporter else Plan.Basic)) {
                        { navController.popBackStack() }
                    } else {
                        null
                    }
                CompositionLocalProvider(
                    LocalUpgradeWaitForRefresh provides waitForRefresh,
                    com.bringyour.network.ui.upgrade.LocalOutOfDataUpsellTapped provides outOfDataTapped,
                ) {
                    UpgradeScreen(
                        navController = navController,
                        planViewModel = planViewModel,
                        subscriptionBalanceViewModel = subscriptionBalanceViewModel,
                        onStripePaymentSuccess = {
                            // the overlay follows the server's confirmation (purchaseConfirmedSequence)
                            subscriptionBalanceViewModel.confirmPurchase()
                            navController.popBackStack()
                        },
                    )
                }
            }

            // a monthly card plan changes to yearly (Account's button, BuyProOffer.kt)
            composable<Route.ChangeToYearly>(
                enterTransition = NavigationAnimations.enterTransition(),
                exitTransition = NavigationAnimations.exitTransition(),
                popEnterTransition = NavigationAnimations.popEnterTransition(),
                popExitTransition = NavigationAnimations.popExitTransition()
            ) {
                ChangeToYearlyScreen(
                    close = { changed ->
                        // the plan, its details and the button beside it are read again
                        subscriptionBalanceViewModel.fetchSubscriptionBalance()
                        subscriptionBalanceViewModel.refreshSubscriptionState()
                        navController.popBackStack<Route.ChangeToYearly>(inclusive = true)
                        if (changed) {
                            overlayViewModel.launchSunglassesFlight()
                            overlayViewModel.launch(OverlayMode.Upgrade)
                        }
                    },
                    openPlans = {
                        navController.popBackStack<Route.ChangeToYearly>(inclusive = true)
                        navController.navigateToUpgrade(com.bringyour.sdk.Sdk.PaywallEntryPointGetPro)
                    },
                )
            }

            // the device list, top level like the upgrade: the client limit
            // notice on the connect screen opens it, and so does Settings
            composable<Route.ManageDevices>(
                enterTransition = NavigationAnimations.enterTransition(),
                exitTransition = NavigationAnimations.exitTransition(),
                popEnterTransition = NavigationAnimations.popEnterTransition(),
                popExitTransition = NavigationAnimations.popExitTransition()
            ) {
                ManageDevicesScreen(navController = navController)
            }

            navigation<Route.AccountContainer>(
                startDestination = Route.Account,
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None }
            ) {
                composable<Route.Account> {
                    if (accountListDetail) {
                        // the list is beside it: no screen chosen yet
                        AccountDetailPlaceholder()
                    } else {
                        accountScreen { route -> navController.navigate(route) }
                    }
                }
                composable<Route.Profile>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { ProfileScreen(
                    navController,
                    accountViewModel,
                    overlayViewModel
                ) }
                composable<Route.NetworkName>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    val names = hiltViewModel<NamePageViewModel>()
                    NamePageScreen(
                        viewModel = names,
                        ways = object : NamePageWays {
                            override fun edit() = profileViewModel.setIsEditingProfile(true)
                            override fun rights() = navController.navigate(Route.NameRights)
                            override fun case(id: String) = navController.navigate(Route.NameCase(id))
                            override fun addresses(host: String) = navController.navigate(Route.NameAddresses(host))
                        },
                        onRenamed = { accountViewModel.refreshNetworkUser() },
                        onBack = { navController.popBackStack() },
                    )
                    NetworkNameSheet(profileViewModel, accountViewModel, onSaved = names::refresh)
                }
                composable<Route.NameCase>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    NameCaseScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack() })
                }
                composable<Route.NameRights>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    NameRightsScreen(
                        viewModel = hiltViewModel(),
                        openCase = { id -> navController.navigate(Route.NameCase(id)) },
                        onBack = { navController.popBackStack() },
                    )
                }
                composable<Route.NameReport>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    NameReportScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack() })
                }
                composable<Route.NameAddresses>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    NameAddressesScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack() })
                }
                composable<Route.Sessions>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    SessionsScreen(navController = navController)
                }
                composable<Route.ApiKeys>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    ApiKeysScreen(navController = navController)
                }
                composable<Route.Settings>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { backStackEntry ->
                    val sidecarSettings = if (sidecarShell) {
                        SidecarSettingsLinks(shell.settingsRows) { setting ->
                            navController.openSidecarSetting(setting, signedIn = accountViewModel.loginMode == LoginMode.Authenticated)
                        }
                    } else {
                        null
                    }
                    if (sidecarSettings != null && accountViewModel.loginMode == LoginMode.Guest) {
                        GuestSettings(
                            links = sidecarSettings,
                            onCreateAccount = { navController.navigate(Route.GuestConversion) },
                            onRate = { navController.navigate(Route.RateUrnetwork) },
                            onBack = { navController.popBackStack() },
                        )
                        return@composable
                    }
                    // opened by the product-updates prompt's Open Settings,
                    // which may reuse a Settings already on top: a flow, so
                    // that one sees it too
                    val productUpdatesOpenedByPrompt by backStackEntry.savedStateHandle
                        .getStateFlow(SETTINGS_OPENED_BY_PRODUCT_UPDATES_PROMPT, false)
                        .collectAsState()
                    // the plan row shows the trial: its details are read again
                    // (SubscriptionStateTracker.Refresh)
                    LaunchedEffect(Unit) {
                        subscriptionBalanceViewModel.refreshSubscriptionState()
                    }
                    SettingsScreen(
                        navController,
                        accountViewModel,
                        planViewModel,
                        settingsViewModel,
                        overlayViewModel,
                        activityResultSender,
                        earningsViewModel,
                        isPro = isPro,
                        currentStore = subscriptionBalanceViewModel.currentStore.collectAsState().value,
                        // a payment that did not go through, another plan beside a
                        // crypto payment, then the free trial's status
                        planNotices = {
                            PaymentPastDueNotice(
                                subscriptionBalanceViewModel = subscriptionBalanceViewModel,
                                openUpgrade = { navController.navigateToUpgrade(com.bringyour.sdk.Sdk.PaywallEntryPointPaymentFailed) },
                            )
                            OtherPlanNotice(subscriptionBalanceViewModel = subscriptionBalanceViewModel)
                            TrialStatusLine(subscriptionBalanceViewModel = subscriptionBalanceViewModel)
                        },
                        shownPlan = subscriptionBalanceViewModel.shownPlan.collectAsState().value,
                        retryPlan = subscriptionBalanceViewModel.refreshSubscriptionBalance,
                        pollSubscriptionBalance = { subscriptionBalanceViewModel.pollSubscriptionBalance() },
                        trialReminderEnabled = subscriptionBalanceViewModel.trialReminderEnabled.collectAsState().value,
                        setTrialReminderEnabled = subscriptionBalanceViewModel::setTrialReminderEnabled,
                        // the feedback survey's place in the shell (Q-UI-16)
                        openRateUrnetwork = if (sidecarShell) {
                            { navController.navigate(Route.RateUrnetwork) }
                        } else {
                            null
                        },
                        sidecarSettings = sidecarSettings,
                        settingsToConfirm = if (sidecarSettings == null) null else {
                            settingsToConfirmRow(SettingsToConfirmPlace.Settings, onOpen = { navController.navigate(Route.SettingsToConfirm) })
                        },
                        openTeam = if (sidecarShell) {
                            { networkId ->
                                navController.navigate(Route.Team) { launchSingleTop = true }
                                navController.currentBackStackEntry?.savedStateHandle?.set(WANTED_TEAM, networkId)
                            }
                        } else {
                            null
                        },
                        productUpdatesOpenedByPrompt = productUpdatesOpenedByPrompt,
                    )
                }
                composable<AgentSettingsRoute>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition(),
                ) {
                    if (sidecarShell) {
                        AgentSettingsScreen(
                            onBack = { navController.popBackStack() },
                            openInstructions = { navController.navigate(BotAgentInstructionsRoute) },
                            openGit = { navController.navigate(GitRoute()) },
                            openAssistants = { navController.navigate(Route.Assistants) },
                            openFolders = { navController.navigate(GivenFoldersRoute) },
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                botPage<GivenFoldersRoute> {
                    if (sidecarShell) {
                        GivenFoldersScreen(onBack = { navController.popBackStack() })
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                botPage<GitRoute> { entry ->
                    if (sidecarShell) {
                        GitScreen(
                            onBack = { navController.popBackStack() },
                            pages = GitPages(
                                connectedServices = { navController.navigate(Route.ConnectedServices) },
                                providerKeys = { navController.navigate(Route.BotModelSettings) },
                                plans = { navController.navigate(Route.Plans) },
                            ),
                            openPerson = entry.toRoute<GitRoute>().person,
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                botPage<BotAgentInstructionsRoute> {
                    if (sidecarShell) {
                        BotAgentInstructionsScreen(hiltViewModel(), onBack = { navController.popBackStack() })
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.AutomaticApprovals>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition(),
                ) {
                    if (sidecarShell) {
                        AutoApprovalsScreen(
                            viewModel = hiltViewModel(),
                            onBack = { navController.popBackStack() },
                            openDisclosures = { navController.navigate(Route.Disclosures) },
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.Assistants>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition(),
                ) {
                    if (sidecarShell) {
                        AssistantsScreen(
                            viewModel = hiltViewModel(),
                            onBack = { navController.popBackStack() },
                            openApprovals = { navController.navigate(Route.PendingApprovals) },
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.LastingApprovals>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition(),
                ) {
                    if (sidecarShell) {
                        LastingApprovalsScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack() })
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.PendingApprovals>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition(),
                ) {
                    if (sidecarShell) {
                        ApprovalsScreen(
                            viewModel = hiltViewModel(),
                            onBack = { navController.popBackStack() },
                            openRemoval = { alarm, device -> navController.navigate(Route.AlarmedDevice(alarm, device)) { launchSingleTop = true } },
                            openSession = { name -> navController.navigate(BotAgentCardRoute(name)) { launchSingleTop = true } },
                            openDevice = { approvalId, sidecarId -> navController.navigate(Route.DeviceApproval(approvalId, sidecarId)) { launchSingleTop = true } },
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.SettingsToConfirm>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition(),
                ) {
                    if (sidecarShell) {
                        SettingsToConfirmScreen(onBack = { navController.popBackStack() })
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.WaitingApproval>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition(),
                ) { entry ->
                    if (sidecarShell) {
                        ApprovalsScreen(
                            viewModel = hiltViewModel(entry),
                            onBack = { navController.popBackStack() },
                            openRemoval = { alarm, device -> navController.navigate(Route.AlarmedDevice(alarm, device)) { launchSingleTop = true } },
                            openSession = { name -> navController.navigate(BotAgentCardRoute(name)) { launchSingleTop = true } },
                            openDevice = { approvalId, sidecarId -> navController.navigate(Route.DeviceApproval(approvalId, sidecarId)) { launchSingleTop = true } },
                            approvalId = entry.toRoute<Route.WaitingApproval>().approvalId,
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.Privacy>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition(),
                ) {
                    if (sidecarShell) {
                        PrivacyScreen(
                            onErase = { navController.navigate(it) },
                            openConnectedServices = { navController.navigate(Route.ConnectedServices) },
                            onBack = { navController.popBackStack() },
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                recordEraseScreen(navController)
                composable<Route.NoticeSettings>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition(),
                ) {
                    if (sidecarShell) {
                        NoticeSettingsScreen(onBack = { navController.popBackStack() })
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.Disclosures>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition(),
                ) {
                    if (sidecarShell) {
                        DisclosuresScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack() })
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.OtherDevices>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition(),
                ) {
                    if (sidecarShell) {
                        OtherDevicesScreen(
                            viewModel = hiltViewModel(),
                            openApproval = { approvalId, sidecarId -> navController.navigate(Route.DeviceApproval(approvalId, sidecarId)) },
                            openMove = { navController.navigate(Route.StorageMove()) },
                            openConnectedServices = { navController.navigate(Route.ConnectedServices) },
                            openDeletions = { navController.navigate(BurnerRoute.RemovedDeletions) },
                            openHiddenTexts = { navController.navigate(BurnerRoute.HiddenTexts) },
                            onBack = { navController.popBackStack() },
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.AlarmedDevice>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition(),
                ) { entry ->
                    if (sidecarShell) {
                        val alarmed = entry.toRoute<Route.AlarmedDevice>()
                        OtherDevicesScreen(
                            viewModel = hiltViewModel(),
                            openApproval = { approvalId, sidecarId -> navController.navigate(Route.DeviceApproval(approvalId, sidecarId)) },
                            openMove = { navController.navigate(Route.StorageMove()) },
                            openConnectedServices = { navController.navigate(Route.ConnectedServices) },
                            openDeletions = { navController.navigate(BurnerRoute.RemovedDeletions) },
                            openHiddenTexts = { navController.navigate(BurnerRoute.HiddenTexts) },
                            onBack = { navController.popBackStack() },
                            alarm = alarmed.alarmId,
                            alarmDevice = alarmed.deviceKey,
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.CalendarLinks>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition(),
                ) {
                    if (sidecarShell) {
                        CalendarsScreen(
                            viewModel = hiltViewModel(),
                            openConnectedServices = { navController.navigate(Route.ConnectedServices) },
                            onBack = { navController.popBackStack() },
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }

                composable<Route.CalendarSetAgain>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition(),
                ) { entry ->
                    if (sidecarShell) {
                        CalendarsScreen(
                            viewModel = hiltViewModel(),
                            openConnectedServices = { navController.navigate(Route.ConnectedServices) },
                            onBack = { navController.popBackStack() },
                            setAgain = entry.toRoute<Route.CalendarSetAgain>().key,
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }

                composable<Route.ConnectedServices>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition(),
                ) { entry ->
                    if (sidecarShell) {
                        ConnectionsScreen(
                            viewModel = hiltViewModel(),
                            onBack = { navController.popBackStack() },
                            openDisclosures = { navController.navigate(Route.Disclosures) },
                            openCalendar = { key -> navController.navigate(Route.CalendarSetAgain(key)) { launchSingleTop = true } },
                        )
                    } else {
                        val currentEntry by navController.currentBackStackEntryAsState()
                        LaunchedEffect(currentEntry, entry) {
                            if (currentEntry === entry) navController.popBackStack()
                        }
                    }
                }

                composable<Route.ServiceAsked>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition(),
                ) { entry ->
                    if (sidecarShell) {
                        ConnectionsScreen(
                            viewModel = hiltViewModel(),
                            asked = entry.toRoute<Route.ServiceAsked>(),
                            onBack = { navController.popBackStack() },
                            openDisclosures = { navController.navigate(Route.Disclosures) },
                            openCalendar = { key -> navController.navigate(Route.CalendarSetAgain(key)) { launchSingleTop = true } },
                        )
                    } else {
                        val currentEntry by navController.currentBackStackEntryAsState()
                        LaunchedEffect(currentEntry, entry) {
                            if (currentEntry === entry) navController.popBackStack()
                        }
                    }
                }

                // Account -> Settings -> Rate URnetwork: the survey the Support
                // tab holds while the gate is closed
                composable<Route.RateUrnetwork>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    RateUrnetworkScreen(
                        onBack = { navController.popBackStack() },
                        overlayViewModel = overlayViewModel,
                        bundleStore = bundleStore,
                    )
                }

                // Account -> Network (A1): the location and provider chooser
                composable<Route.AccountNetwork>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    BrowseLocationsScreen(
                        navController = navController,
                        connectViewModel = connectViewModel,
                        locationsListViewModel = locationsListViewModel,
                        connectActionsSheetState = connectActionsSheetState,
                        listPosition = locationListPosition,
                    )
                }

                // Account -> Account (A1): the person's own pages
                composable<Route.AccountPages>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { entry ->
                    // a tap while this page leaves opens nothing over the next one
                    val shows = { navController.currentBackStackEntry === entry }
                    AccountPagesScreen(
                        rows = accountRowsViewModel?.page().orEmpty(),
                        guest = accountViewModel.loginMode != LoginMode.Authenticated,
                        navigate = { if (shows()) navController.navigate(it) },
                        onBack = { if (shows()) navController.popBackStack() },
                    )
                }

                // Account -> Account -> Custom domain, for a network that is no Team
                composable<Route.AccountDomains>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { entry ->
                    if (sidecarShell) {
                        AccountDomainsScreen(hiltViewModel(entry), onBack = { if (navController.currentBackStackEntry === entry) navController.popBackStack() })
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }

                // Account -> Leaderboard (A2) in the shell, beside the list
                // from medium width (Q-UI-17)
                composable<Route.AccountLeaderboard>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    AccountLeaderboardScreen(
                        onBack = { navController.popBackStack() },
                        onOpenEarnings = openEarningsTop200,
                        protocolTabRequested = protocolTabRequested,
                        onProtocolTabShown = consumeProtocolTabRequest,
                    )
                }

                // Account's rows for the areas the sdk does not serve yet (A1):
                // each opens its coming screen until its track builds it
                composable<Route.ComputeBalance>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { entry ->
                    if (sidecarShell) {
                        BalanceScreen(
                            onBack = { navController.popBackStack() },
                            openStorage = { navController.navigate(Route.Storage) },
                            storageLinks = navController.storageLinks(),
                        )
                    } else {
                        val currentEntry by navController.currentBackStackEntryAsState()
                        LaunchedEffect(currentEntry, entry) {
                            if (currentEntry === entry) navController.popBackStack()
                        }
                    }
                }
                composable<Route.Team>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { entry ->
                    // a tap while this page leaves opens nothing over the next one
                    val shows = { navController.currentBackStackEntry === entry }
                    val wantsProjects by remember(entry) { entry.savedStateHandle.getStateFlow(WANTED_TEAM_PROJECTS, false) }.collectAsState()
                    TeamScreen(
                        viewModel = hiltViewModel(entry),
                        onBack = { if (shows()) navController.popBackStack() },
                        onOpenDevices = { if (shows()) navController.navigate(Route.ManageDevices) },
                        onJoin = { if (shows()) navController.navigate(Route.TeamJoin) },
                        onAsk = { if (shows()) navController.navigate(Route.TeamAsk) },
                        onOpenApprovals = { if (shows()) navController.navigate(Route.PendingApprovals) },
                        balance = subscriptionBalanceViewModel,
                        onMoveStorage = { if (shows()) navController.navigate(Route.StorageMove(com.bringyour.sdk.Sdk.SidecarStorageMovePlanTeam)) },
                        onSupport = { if (shows()) openSupport() },
                        takeWanted = { entry.savedStateHandle.remove<String>(WANTED_TEAM) },
                        takeWantedPlan = { entry.savedStateHandle.remove<Boolean>(WANTED_TEAM_PLAN) == true },
                        wantsProjects = wantsProjects,
                        onProjectsOpened = { entry.savedStateHandle[WANTED_TEAM_PROJECTS] = false },
                        onOpenAgent = { name -> if (shows()) navController.navigate(BotAgentCardRoute(name)) },
                        onNewRepository = {
                            if (shows()) {
                                navController.navigate(Route.Storage)
                                navController.currentBackStackEntry?.savedStateHandle?.set(WANTED_REPOSITORY, true)
                            }
                        },
                    )
                }
                // whoever was sent an invitation, whatever their own network has
                composable<Route.TeamJoin>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    TeamJoinScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack() })
                }
                composable<Route.TeamAsk>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { entry ->
                    // it leaves by itself where the Sidecar's pages close, once
                    TeamAskScreen(
                        viewModel = hiltViewModel(entry),
                        onBack = { if (navController.currentBackStackEntry === entry) navController.popBackStack() },
                    )
                }
                composable<Route.DeviceApproval>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { entry ->
                    val device = entry.toRoute<Route.DeviceApproval>()
                    DeviceApprovalScreen(
                        viewModel = hiltViewModel(entry),
                        approvalId = device.approvalId,
                        sidecarId = device.sidecarId,
                        onBack = { if (navController.currentBackStackEntry === entry) navController.popBackStack() },
                    )
                }
                composable<Route.Bridge>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    if (sidecarShell) {
                        val plans = LocalPlanSheets.current
                        BridgeScreen(
                            viewModel = hiltViewModel(),
                            onBack = { navController.popBackStack() },
                            onHarness = navController::openHarness,
                            onNewEnclave = { why -> plans?.openEnclave(false, why) },
                            onNetworkShares = { targetKey -> navController.navigate(Route.NetworkShares(targetKey)) },
                            openApprovals = { navController.navigate(Route.PendingApprovals) },
                            openDomains = { navController.navigate(Route.AccountDomains) { launchSingleTop = true } },
                            openSupport = { navController.navigate(Route.SupportConversation) },
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.NetworkShares>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { entry ->
                    if (sidecarShell) {
                        NetworkSharesScreen(
                            viewModel = hiltViewModel(),
                            targetKey = entry.toRoute<Route.NetworkShares>().targetKey,
                            openApprovals = { navController.navigate(Route.PendingApprovals) },
                            onBack = { navController.popBackStack() },
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.ConnectedApps>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    if (sidecarShell) {
                        ConnectedAppsScreen(
                            viewModel = hiltViewModel(),
                            onBack = { navController.popBackStack() },
                            openApplications = { navController.navigate(Route.Applications) { launchSingleTop = true } },
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.Applications>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    if (sidecarShell) {
                        ApplicationsScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack() })
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.Storage>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { entry ->
                    val wantsRepository by remember(entry) { entry.savedStateHandle.getStateFlow(WANTED_REPOSITORY, false) }.collectAsState()
                    val wantsExport by remember(entry) { entry.savedStateHandle.getStateFlow(WANTED_EXPORT, false) }.collectAsState()
                    val wantedPage by remember(entry) { entry.savedStateHandle.getStateFlow(WANTED_REPOSITORY_PAGE, "") }.collectAsState()
                    // the page itself has no row to itself
                    if (sidecarShell) CompositionLocalProvider(LocalSignedOutStorage provides null) {
                        StorageScreen(
                            viewModel = hiltViewModel(),
                            links = StorageLinks(
                                pair = { navController.navigate(Route.StoragePairing) },
                                chooseIndexer = burnerStoreAction(),
                                cloudMachines = { navController.navigate(Route.CloudMachines()) },
                                cloudMachine = { key -> navController.navigate(Route.CloudMachines(key)) },
                                moveToHosted = { navController.navigate(Route.StorageMove(com.bringyour.sdk.Sdk.SidecarStorageMovePlanPro)) },
                                moveHome = { navController.navigate(Route.StorageMove(MOVE_HOME)) },
                                moveToDevice = { navController.navigate(Route.StorageMove(MOVE_TO_DEVICE)) },
                                planEnd = navController.storageLinks(),
                                takeBack = { navController.navigate(Route.TakeBack(it)) { launchSingleTop = true } },
                                oldVersions = { navController.navigate(Route.OldVersions) },
                                unsent = { navController.navigate(Route.UnsentChanges) },
                                takeout = { navController.navigate(Route.Takeout) },
                                join = { navController.navigate(Route.StorageJoin) },
                                copies = { navController.navigate(Route.StorageCopies) },
                                bringBack = { navController.navigate(Route.StorageBringBack) },
                            ),
                            onBack = { navController.popBackStack() },
                            wantsRepository = wantsRepository,
                            onRepositoryOpened = { entry.savedStateHandle[WANTED_REPOSITORY] = false },
                            wantsExport = wantsExport,
                            onExportOpened = { entry.savedStateHandle[WANTED_EXPORT] = false },
                            wantedPage = wantedPage,
                            onPageOpened = { entry.savedStateHandle[WANTED_REPOSITORY_PAGE] = "" },
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.OldVersions>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    if (sidecarShell) {
                        OldVersionsScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack() })
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.UnsentChanges>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    if (sidecarShell) {
                        UnsentScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack() })
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.Takeout>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    if (sidecarShell) {
                        TakeoutScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack() })
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.StoragePairing>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    if (sidecarShell) {
                        StoragePairScreen(onBack = { navController.popBackStack() }, onChooseStore = burnerStoreAction())
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.StorageJoin>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    if (sidecarShell) {
                        StorageJoinScreen(onBack = { navController.popBackStack() })
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.StorageBringBack>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    if (sidecarShell) {
                        StorageBringBackScreen(viewModel = hiltViewModel(), onBack = { navController.popBackStack() })
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.StorageCopies>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    if (sidecarShell) {
                        StorageCopiesScreen(onBack = { navController.popBackStack() })
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.StorageMove>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { entry ->
                    if (sidecarShell) {
                        // a tap while this page leaves opens nothing over the next one
                        val shows = { navController.currentBackStackEntry === entry }
                        val wanted = entry.toRoute<Route.StorageMove>().wanted
                        StorageMoveScreen(
                            viewModel = hiltViewModel(),
                            onBack = { if (shows()) navController.popBackStack() },
                            links = navController.storageLinks(shows) { plan ->
                                when {
                                    // the purchase is under this page, which it led to
                                    wanted == com.bringyour.sdk.Sdk.SidecarStorageMovePlanTeam -> navController.popBackStack()
                                    plan.ifEmpty { wanted } == com.bringyour.sdk.Sdk.SidecarStorageMovePlanPro -> navController.navigate(Route.Upgrade)
                                    else -> navController.navigate(Route.Team)
                                }
                            },
                            wanted = wanted,
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.CloudSetup>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { entry ->
                    val route = entry.toRoute<Route.CloudSetup>()
                    val opened = CloudEntry.entries.firstOrNull { it.name == route.entry }
                    if (sidecarShell && opened != null) {
                        CloudSetupScreen(
                            viewModel = hiltViewModel(),
                            entry = opened,
                            onBack = { navController.popBackStack() },
                            resumeKey = route.key,
                            links = CloudLinks(
                                approvals = { navController.navigate(Route.PendingApprovals) },
                                machines = { key -> navController.navigate(Route.CloudMachines(key)) },
                                // the machine is only named by now: the move to it is chosen there
                                moveStorage = { navController.navigate(Route.StorageMove(MOVE_TO_DEVICE)) },
                            ),
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.CloudMachines>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { entry ->
                    if (sidecarShell) {
                        CloudMachinesScreen(
                            viewModel = hiltViewModel(),
                            openKey = entry.toRoute<Route.CloudMachines>().key,
                            links = CloudMachineLinks(
                                setup = { key, kindId -> navController.navigate(Route.CloudSetup(CloudEntry.of(kindId).name, key)) },
                                // off the machine that is to be deleted: no move stands yet
                                moveStorage = { navController.navigate(Route.StorageMove(MOVE_TO_DEVICE)) },
                            ),
                            onBack = { navController.popBackStack() },
                        )
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }
                composable<Route.Plans>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { entry ->
                    if (sidecarShell) {
                        PlansScreen(onBack = { navController.popBackStack() }, openKey = entry.savedStateHandle.providerKeyToOpen())
                    } else {
                        LaunchedEffect(navController) { navController.popBackStack() }
                    }
                }

                composable<Route.Vless>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    VlessSettingsScreen(navController = navController)
                }

                composable<Route.HotspotProxy>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    HotspotProxyScreen(navController = navController)
                }

                composable<Route.ProviderIdentities>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    ProviderIdentitiesScreen(
                        navController = navController,
                    )
                }

                composable<Route.Extenders>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    ExtendersScreen(
                        navController = navController,
                    )
                }

                composable<Route.ShareExtenders>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    ShareExtendersScreen(
                        navController = navController,
                    )
                }

                composable<Route.ImportExtenders>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    ImportExtendersScreen(
                        navController = navController,
                    )
                }

                composable<Route.Developer>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    DeveloperScreen(navController = navController)
                }

                composable<Route.LogViewer>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    LogViewerScreen(navController = navController)
                }

                composable<Route.Licenses>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    LicensesScreen(navController = navController)
                }

                composable<Route.LicenseDetail>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) { backStackEntry ->
                    val route: Route.LicenseDetail = backStackEntry.toRoute()
                    LicenseDetailScreen(navController = navController, index = route.index)
                }

                composable<Route.BlockedRegions>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    BlockedRegionsScreen(
                        navController = navController,
                        getLocationColor = locationsListViewModel.getLocationColor
                    )
                }

                composable<Route.ExcludedExitLocations>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    ExcludedExitLocationsScreen(
                        navController = navController,
                        getLocationColor = locationsListViewModel.getLocationColor,
                        // a connection the change affects connects again
                        excludedExitLocationsChanged = connectViewModel.excludedExitLocationsChanged,
                    )
                }

                composable<Route.BalanceCodes>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    BalanceCodesScreen(
                        navController = navController,
                        subscriptionBalanceViewModel = subscriptionBalanceViewModel,
                    )
                }

                composable<Route.Earnings>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    EarningsScreen(
                        navController = navController,
                        earningsViewModel = earningsViewModel,
                        overlayViewModel = overlayViewModel,
                        totalAccountPoints = accountPointsViewModel.totalAccountPoints.collectAsState().value,
                        payoutPoints = accountPointsViewModel.payoutPoints.collectAsState().value,
                        referralPoints = accountPointsViewModel.referralPoints.collectAsState().value,
                        multiplierPoints = accountPointsViewModel.multiplierPoints.collectAsState().value,
                        reliabilityPoints = accountPointsViewModel.reliabilityPoints.collectAsState().value,
                        fetchAccountPoints = { accountPointsViewModel.fetchAccountPoints() },
                        reliabilityWindow = reliabilityWindow,
                        accountPointsFailed = accountPointsViewModel.pointsLoad.collectAsState().value == SectionLoad.Failed,
                        onSeeProtocolBoard = openProtocolLeaderboard,
                        // a guest gets no payout key, only the wallet card
                        isGuest = isGuestNetwork,
                    )
                }

                composable<Route.Top200Sign>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    Top200SignScreen(
                        navController = navController,
                    )
                }

                composable<Route.Top200Claim>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    Top200ClaimScreen(
                        onBack = { navController.popBackStack() },
                        // Earnings at its payout card, the one below this screen if there is one
                        onSetUpPayouts = {
                            earningsViewModel.requestPayoutCardFocus()
                            if (!navController.popBackStack(Route.Earnings, inclusive = false)) {
                                navController.navigate(Route.Earnings)
                            }
                        },
                        onSeeProtocolBoard = openProtocolLeaderboard,
                    )
                }

                composable<Route.BittensorConvert>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    BittensorConvertScreen(
                        onBack = { navController.popBackStack() },
                    )
                }

                composable<Route.Referrals>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    ReferralsScreen(
                        navController = navController,
                        referralCodeViewModel = referralCodeViewModel,
                        referralCode = referralCodeViewModel.referralCode.collectAsState().value,
                        referralCodeLoad = referralCodeViewModel.codeLoad.collectAsState().value,
                        retryReferralCode = referralCodeViewModel.retryReferralCode,
                        totalReferrals = totalReferralCount,
                        referralPoints = accountPointsViewModel.referralPoints.collectAsState().value,
                        pointsLoad = accountPointsViewModel.pointsLoad.collectAsState().value,
                        fetchAccountPoints = { accountPointsViewModel.fetchAccountPoints() },
                    )
                }

                composable<Route.Widgets>(
                    enterTransition = NavigationAnimations.enterTransition(),
                    exitTransition = NavigationAnimations.exitTransition(),
                    popEnterTransition = NavigationAnimations.popEnterTransition(),
                    popExitTransition = NavigationAnimations.popExitTransition()
                ) {
                    WidgetsScreen(navController = navController)
                }
            }
        }
    }

}

// the network id of the Team that a page led to, with the Team page's entry
private const val WANTED_TEAM = "wanted_team"

// that the page of the Team's plan was wanted, with the same entry
private const val WANTED_TEAM_PLAN = "wanted_team_plan"

// the notice that a teammate answered a request leads to the Team's repositories, also where Team is open already
internal const val WANTED_TEAM_PROJECTS = "wanted_team_projects"

// that "New repository" was wanted, with the entry of Storage
private const val WANTED_REPOSITORY = "wanted_repository"

// the key of the repository whose page was wanted, with the same entry
internal const val WANTED_REPOSITORY_PAGE = "wanted_repository_page"

// that the export was wanted, with the same entry
private const val WANTED_EXPORT = "wanted_export"

private const val ANIMATION_DURATION = 280
private const val HORIZONTAL_OFFSET_FACTOR = 0.07f // Subtle horizontal movement (7% of screen width)

/** Puts a landing's screens on the tab that shows. Where the last one shows already and is to stay, it stays with what is under it. */
internal fun NavController.openShellScreens(landing: ShellLanding, shellOpen: Boolean) {
    val last = landing.screenIds.lastOrNull()?.let { shellPage(it, shellOpen, landing.itemId) }
    if (landing.once && landing.itemId.isEmpty() && last != null && currentDestination?.hasRoute(last::class) == true) {
        return
    }
    landing.screenIds.forEach { screenId ->
        // an agent that is done on another device: its session there
        if (screenId == "session") openSession(BotRemoteSessionRoute(landing.harnessId, landing.itemId, landing.runId), landing.once)
        else openShellScreen(screenId, shellOpen, landing.once, landing.itemId)
    }
}

/**
 * Opens a screen the sdk's shell names (its SidecarShellScreen ids), of
 * [itemId] where there are many; [once] keeps the one that already shows.
 */
private fun NavController.openShellScreen(screenId: String, shellOpen: Boolean, once: Boolean, itemId: String = "") {
    when (screenId) {
        // a connect that insufficient balance blocked: the upgrade the connect screen offers in place of Connect
        "upgrade_for_balance" -> navigateToUpgradeForBalanceBlock()
        // the welcome offer, while it is active
        "upgrade_for_email" -> navigateToUpgrade(com.bringyour.sdk.Sdk.PaywallEntryPointEmailLink)
        // the payout key's reminder: Earnings with its Key screen
        "earnings_key" -> BittensorKeyScreenRequests.openReminder()
        // the answer to a request of the person's own. Which request it was, the page doesn't need
        "team_projects" -> {
            navigate(Route.Team) { launchSingleTop = true }
            currentBackStackEntry?.savedStateHandle?.set(WANTED_TEAM_PROJECTS, true)
        }
        else -> shellPage(screenId, shellOpen, itemId)?.let { page -> navigate(page) { launchSingleTop = once } }
    }
}

/** Opens [session] over what shows, unless [once] and it shows already, by whatever name it was opened. */
private fun NavController.openSession(session: BotRemoteSessionRoute, once: Boolean) {
    val shown = currentBackStackEntry?.takeIf { it.destination.hasRoute<BotRemoteSessionRoute>() }?.toRoute<BotRemoteSessionRoute>()
    if (!once || shown?.copy(holder = "", label = "") != session) navigate(session)
}

/** The page behind a SidecarShellScreen id; null for one that is no page of its own or not in this app. */
private fun shellPage(screenId: String, shellOpen: Boolean, itemId: String): Any? =
    when (screenId) {
        "settings" -> Route.Settings
        "survey" -> if (shellOpen) Route.RateUrnetwork else Route.Support
        "widgets" -> Route.Widgets
        "needs_you" -> BotAgentsFeedRoute
        // a program that finished (T14)
        "program" -> BotProgramsPage.Program(itemId)
        // what a notice of a wake names
        "approval" -> Route.WaitingApproval(itemId)
        // somebody's claim on the network's name
        "network_name" -> Route.NetworkName
        "mail_message" -> BurnerRoute.Message(itemId)
        "approvals" -> Route.PendingApprovals
        "provider_locations" -> Route.ProviderLocations
        "contract_stats" -> Route.ContractStats(provider = false)
        "storage" -> Route.Storage
        "storage_move" -> Route.StorageMove()
        "upgrade_for_balance", "upgrade_for_email" -> Route.Upgrade
        else -> null
    }

/** The pages that a storage's buttons open, while [shows]. [pay] opens where its plan is paid. */
private fun NavController.storageLinks(
    shows: () -> Boolean = { true },
    pay: (planId: String) -> Unit = { navigate(if (it == com.bringyour.sdk.Sdk.SidecarStorageMovePlanPro) Route.Upgrade else Route.Team) },
) = StorageMoveLinks(
    plan = { if (shows()) navigate(Route.Upgrade) },
    pay = { plan -> if (shows()) pay(plan) },
    balance = { if (shows()) navigate(Route.ComputeBalance) },
    home = { if (shows()) navigate(Route.StorageMove(MOVE_HOME)) },
    takeout = { if (shows()) navigate(Route.Takeout) },
    export = {
        if (shows()) {
            navigate(Route.Storage)
            currentBackStackEntry?.savedStateHandle?.set(WANTED_EXPORT, true)
        }
    },
    support = { text -> if (shows()) openSupport(text) },
    devices = { if (shows()) navigate(Route.OtherDevices) },
    copies = { if (shows()) navigate(Route.StorageCopies) },
    cloudMachine = { key -> if (shows()) navigate(Route.CloudMachines(key)) },
)

private fun NavController.openSidecarSetting(setting: SidecarSetting, signedIn: Boolean) {
    when (setting) {
        SidecarSetting.PendingApprovals -> navigate(Route.PendingApprovals)
        SidecarSetting.AutomaticApprovals -> navigate(Route.AutomaticApprovals)
        SidecarSetting.LastingApprovals -> navigate(Route.LastingApprovals)
        SidecarSetting.Privacy -> navigate(Route.Privacy)
        SidecarSetting.Disclosures -> navigate(Route.Disclosures)
        SidecarSetting.Notices -> navigate(Route.NoticeSettings)
        SidecarSetting.OtherDevices -> navigate(Route.OtherDevices)
        // on a device that is set up the same page makes a code
        SidecarSetting.RecoveryCode -> navigate(Route.SetUp)
        SidecarSetting.ConnectedServices -> navigate(Route.ConnectedServices)
        SidecarSetting.Calendars -> navigate(Route.CalendarLinks)
        SidecarSetting.Agents -> navigate(AgentSettingsRoute)
        SidecarSetting.Models -> navigate(Route.BotModelSettings)
        SidecarSetting.Memory -> navigate(SettingsMemoryRoute)
        SidecarSetting.Skills -> navigate(SettingsSkillsRoute)
        SidecarSetting.DefaultMentor -> navigate(BotProgramsPage.Amplifiers())
        SidecarSetting.Widgets -> navigate(Route.Widgets)
        SidecarSetting.Extenders -> navigate(if (signedIn) Route.Extenders else Route.GuestConversion)
    }
}

object NavigationAnimations {
    // Forward navigation (entering a new screen) - fade in with subtle slide from right
    fun enterTransition(): AnimatedContentTransitionScope<*>.() -> EnterTransition = {
        fadeIn(
            animationSpec = tween(
                durationMillis = ANIMATION_DURATION,
                easing = LinearOutSlowInEasing
            )
        ) + slideInHorizontally(
            initialOffsetX = { fullWidth -> (fullWidth * HORIZONTAL_OFFSET_FACTOR).toInt() },
            animationSpec = tween(
                durationMillis = ANIMATION_DURATION,
                easing = LinearOutSlowInEasing
            )
        )
    }

    // Forward navigation (exiting the current screen) - simple fade out
    fun exitTransition(): AnimatedContentTransitionScope<*>.() -> ExitTransition = {
        fadeOut(
            animationSpec = tween(
                durationMillis = ANIMATION_DURATION * 3/4,  // Slightly faster to feel responsive
                easing = FastOutLinearInEasing
            )
        )
    }

    // Back navigation (entering previous screen) - fade in with subtle slide from left
    fun popEnterTransition(): AnimatedContentTransitionScope<*>.() -> EnterTransition = {
        fadeIn(
            animationSpec = tween(
                durationMillis = ANIMATION_DURATION,
                easing = LinearOutSlowInEasing
            )
        )
    }

    // Back navigation (exiting current screen) - fade out with subtle slide to right
    fun popExitTransition(): AnimatedContentTransitionScope<*>.() -> ExitTransition = {
        fadeOut(
            animationSpec = tween(
                durationMillis = ANIMATION_DURATION,
                easing = FastOutLinearInEasing
            )
        ) + slideOutHorizontally(
            targetOffsetX = { fullWidth -> (fullWidth * HORIZONTAL_OFFSET_FACTOR).toInt() },
            animationSpec = tween(
                durationMillis = ANIMATION_DURATION,
                easing = FastOutLinearInEasing
            )
        )
    }
}

/** A purchase that failed, with what can be done about it. */
@Composable
internal fun PurchaseErrorDialog(error: String, retry: (() -> Unit)?, dismiss: () -> Unit) {
    FoldSafeAlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(id = R.string.payment_problem)) },
        text = { Text(error) },
        confirmButton = {
            URTextButton(
                onClick = {
                    dismiss()
                    retry?.invoke()
                }
            ) {
                Text(stringResource(id = if (retry != null) R.string.try_again else R.string.close))
            }
        },
        dismissButton = {
            // only a second button when there is actually something to retry
            if (retry != null) {
                URTextButton(onClick = dismiss) { Text(stringResource(id = R.string.close)) }
            }
        }
    )
}
