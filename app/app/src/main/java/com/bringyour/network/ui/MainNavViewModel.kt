package com.bringyour.network.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.navigation.NavController
import com.bringyour.network.DeviceManager
import com.bringyour.network.R
import com.bringyour.network.sidecar.SdkSidecarHost
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.ui.shell.ShellLanding
import com.bringyour.network.ui.shell.ShellUi
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import kotlinx.serialization.Serializable

@HiltViewModel
class MainNavViewModel @Inject constructor(
    deviceManager: DeviceManager,
    private val gate: SidecarAppGate,
    sidecarHost: SdkSidecarHost,
): ViewModel() {

    // a touch anywhere in the app is a use of the sidecar's keychain
    val touched: () -> Unit = sidecarHost::used

    // the tabs that show, the migration bar and the sidecar's rows, as the
    // sdk's shell says them (DESIGN-UI.md Tabs; ui/shell/ShellUi.kt)
    val shell: StateFlow<ShellUi> = gate.ui

    // what a tap on a tab does (ShellTap), and the tab that stays once the bar's tabs changed
    val tabTap: (selected: TopLevelScaffoldRoutes, tapped: TopLevelScaffoldRoutes, atRoot: Boolean) -> String =
        { selected, tapped, atRoot -> gate.tap(selected.tabId, tapped.tabId, atRoot) }

    val tabAfterChange: (TopLevelScaffoldRoutes) -> String = { selected -> gate.tabAfterChange(selected.tabId) }

    // where a widget's, a notification's or an email's link lands, and the feedback survey
    val landing: (link: String) -> ShellLanding? = gate::land
    val surveyLanding: () -> ShellLanding? = gate::landSurvey

    private val _currentTopLevelRoute = MutableStateFlow(TopLevelScaffoldRoutes.CONNECT_CONTAINER)
    val currentTopLevelRoute: StateFlow<TopLevelScaffoldRoutes> = _currentTopLevelRoute.asStateFlow()

    val setCurrentTopLevelRoute: (TopLevelScaffoldRoutes) -> Unit = { route ->
        _currentTopLevelRoute.value = route
    }

    private val _currentRoute = MutableStateFlow<Route?>(null)
    val currentRoute: StateFlow<Route?> = _currentRoute.asStateFlow()

    // Earnings' "See the Protocol leaderboard": the leaderboard shows its
    // Protocol tab once, then the request is consumed, so a later visit keeps
    // the tab the user chose
    private val _protocolTabRequested = MutableStateFlow(false)
    val protocolTabRequested: StateFlow<Boolean> = _protocolTabRequested.asStateFlow()

    val requestProtocolTab: () -> Unit = {
        _protocolTabRequested.value = true
    }

    val consumeProtocolTabRequest: () -> Unit = {
        _protocolTabRequested.value = false
    }

    private val _displayIntroFunnel = MutableStateFlow<Boolean>(false)
    val displayIntroFunnel: StateFlow<Boolean> = _displayIntroFunnel.asStateFlow()

    val setDisplayIntroFunnel: (Boolean) -> Unit = {
        _displayIntroFunnel.value = it
    }

    /**
     * Whether the intro funnel may still be presented. The SDK local-state
     * flag is armed only when a network is created and cleared as soon as the
     * funnel is shown; the gate keeps the in-memory mirror in step with it so
     * a recreated activity (rotation) never re-presents a completed funnel.
     */
    private val introFunnelGate = IntroFunnelGate(
        readCanPrompt = { deviceManager.canPromptIntroFunnel },
        clearCanPrompt = { deviceManager.canPromptIntroFunnel = false },
    )
    val allowDisplayIntroFunnel: StateFlow<Boolean> = introFunnelGate.allow

    val setIntroFunnelLastPrompted: () -> Unit = {
        introFunnelGate.markPrompted()
    }

    val refreshTokenOnForeground: () -> Unit = {
        deviceManager.device?.refreshToken(0)
    }

    val setCurrentRoute: (Route?) -> Unit = { route ->
        _currentRoute.value = route
    }

}

// Route.fromString and IntroRoute.fromString look the route up in RouteLookup.kt's
// table, never through kotlin-reflect. A route added below belongs in that table.

@Serializable
sealed class IntroRoute {
    companion object {
        fun fromString(route: String): Route? = routeFromString(route)
    }

    @Serializable object IntroductionInitial: Route()
    @Serializable object IntroductionUsageBar: Route()
    @Serializable object IntroductionComputeBalance: Route()
    @Serializable object IntroductionSettings: Route()
    @Serializable object IntroductionReferral: Route()
    @Serializable object IntroductionQuickConnect: Route()
    @Serializable object IntroductionOffer: Route()

}

@Serializable
sealed class Route {

    // this is from https://stackoverflow.com/questions/78489838/unable-to-get-route-object-from-currentbackstackentry-in-compose-navigation-outs
    // in order to compare NavDestination.destination with our routes
    companion object {
        fun fromString(route: String): Route? = routeFromString(route)
    }

    @Serializable object ConnectContainer: Route()
    @Serializable object Connect : Route()
    @Serializable object BrowseLocations : Route()
    @Serializable object AccountContainer : Route()
    @Serializable object Leaderboard: Route()

    @Serializable object Upgrade: Route()
    // a legacy guest adds a sign-in method to its network (GuestConversionSheet)
    @Serializable object GuestConversion: Route()
    // Account -> Change to yearly: a monthly card plan (src/cryptoPay's ChangeToYearlyScreen)
    @Serializable object ChangeToYearly: Route()
    @Serializable object Account : Route()
    @Serializable object Support : Route()
    @Serializable object Profile : Route()
    // Account -> Sessions: the account's sign-ins, with sign out
    @Serializable object Sessions : Route()
    // Account -> API keys: the network's API keys, with create and delete
    @Serializable object ApiKeys : Route()
    @Serializable object Settings : Route()
    @Serializable object CalendarLinks : Route()
    // Calendars, with this one set up again: a removed device could still open it
    @Serializable data class CalendarSetAgain(val key: String) : Route()
    @Serializable object ConnectedServices : Route()
    @Serializable object AutomaticApprovals : Route()
    @Serializable object LastingApprovals : Route()
    @Serializable object PendingApprovals : Route()
    // what a removed device may have set, until the person says that it is theirs
    @Serializable object SettingsToConfirm : Route()

    /** The same page, open at the approval a notice named. */
    @Serializable data class WaitingApproval(val approvalId: String) : Route()
    @Serializable object Privacy : Route()
    @Serializable object Disclosures : Route()
    @Serializable object OtherDevices : Route()
    // the same at the removal that answers an alarm, from the approvals: the alarm, and the device it names
    @Serializable data class AlarmedDevice(val alarmId: String, val deviceKey: String) : Route()
    // Settings -> Manage devices, and the client limit notice's Manage devices:
    // the network's devices, each removable to free a slot (ManageDevicesScreen)
    @Serializable object ManageDevices : Route()
    @Serializable object Earnings : Route()
    // Earnings › Top 200 › Sign fleet binding (also opened by ur://top200/sign)
    @Serializable object Top200Sign : Route()
    // Earnings › Top 200: the network's spot (also opened by its notification)
    @Serializable object Top200Claim : Route()
    // Earnings › Convert to TAO
    @Serializable object BittensorConvert : Route()
    @Serializable object Referrals : Route()
    @Serializable object Widgets : Route()
    @Serializable object BlockedRegions: Route()
    // Settings -> Excluded exit locations: the places picks avoid, and their search
    @Serializable object ExcludedExitLocations: Route()
    @Serializable object Vless: Route()
    // Settings -> Hotspot proxy: share the tunnel with hotspot devices (HotspotProxyScreen)
    @Serializable object HotspotProxy: Route()
    @Serializable object Developer: Route()
    // Settings -> View Logs: the last lines of the app's logs (LogViewerScreen)
    @Serializable object LogViewer: Route()
    @Serializable object Licenses: Route()
    @Serializable data class LicenseDetail(val index: Int): Route()
    @Serializable object BalanceCodes: Route()
    @Serializable data class ContractStats(val provider: Boolean) : Route()
    @Serializable object SplitRules : Route()
    @Serializable object AppSplitRules : Route()
    @Serializable object DnsSettings : Route()
    @Serializable data class TransportSettings(val provider: Boolean) : Route()

    @Serializable object ProviderLocations : Route()

    @Serializable object MockLocationGuide : Route()
    @Serializable object ProviderIdentities : Route()

    @Serializable object Extenders : Route()
    @Serializable object ShareExtenders : Route()
    @Serializable object ImportExtenders : Route()

    // the five-tab shell's, while the sidecar gate is open (DESIGN-UI.md
    // Tabs): the Burner and Bot tabs' graphs and first screens (B1, T1), and
    // Support's conversation (S1), which takes the Feedback tab's place
    @Serializable object BurnerContainer : Route()
    @Serializable object BurnerHome : Route()
    @Serializable object BotContainer : Route()
    @Serializable object BotHome : Route()
    // the Bot tab's Models (T4) and its compute balance (T7), opened from T1's
    // model and balance pills; T7 is also Account's Compute balance row
    @Serializable object BotModels : Route()
    // T49, from Settings and from the picker
    @Serializable object BotModelSettings : Route()
    // who can read what a model is given, from Settings > Models and the picker
    @Serializable object BotModelTiers : Route()
    // better settings for a model, found on this device: from Settings > Models
    @Serializable object BotTuning : Route()
    @Serializable object BotBalance : Route()
    @Serializable object SupportConversation : Route()
    // Account -> Leaderboard (A2): the Leaderboard tab's screen, pushed from
    // Account in the shell and beside its list from medium width (Q-UI-17)
    @Serializable object AccountLeaderboard : Route()
    // the locations and providers, opened from Account's list (UI-87)
    @Serializable object AccountNetwork : Route()
    // the person's own pages, behind the list's first row (UI-87)
    @Serializable object AccountPages : Route()
    // the own domains of a network that is no Team, among them (decision 1527). A Team's are in Team (TM9)
    @Serializable object AccountDomains : Route()
    // Account's rows (A1): Compute balance (T7), Team (TM1), Bridge (BR1),
    // Connected apps (A5), Plans (A6), Storage (ST3)
    @Serializable object ComputeBalance : Route()
    @Serializable object Team : Route()
    // The network's name (N1 to N4), from Profile, a notice and X's answer to a claim, which it takes itself
    @Serializable object NetworkName : Route()
    @Serializable data class NameCase(val caseId: String) : Route()
    @Serializable object NameRights : Route()
    // Report this name (N6): the name that was shown, "" to type it, and where (Sdk.SidecarNameReportPlace*)
    @Serializable data class NameReport(val name: String, val placeId: String) : Route()
    // the logins in the person's own Sidecar that use an address at a host under a name that goes
    @Serializable data class NameAddresses(val host: String) : Route()
    // Joining a Team with an invitation (TM2), from Team or from the invitation's link. It carries nothing: the invitation is a secret
    @Serializable object TeamJoin : Route()
    // Asking to be let into the Team as its newcomer's first device (TM2), from Team, S8 or by itself after joining. It carries nothing either
    @Serializable object TeamAsk : Route()
    // The approval of the person's own new device (TM3), from Other devices: the answer of the sdk's OpenDeviceAdmission, and the device
    @Serializable data class DeviceApproval(val approvalId: String, val sidecarId: String) : Route()
    @Serializable object Bridge : Route()
    // what is shared with other networks, from Bridge. targetKey: the row of Bridge to share, "" for the list
    @Serializable data class NetworkShares(val targetKey: String = "") : Route()
    @Serializable object ConnectedApps : Route()
    @Serializable object Plans : Route()
    // T4 opens T61 without carrying an account, machine, offer, code or URL.
    @Serializable object Storage : Route()
    // Its paired devices (ST18), and moving what is stored elsewhere to it (ST7 to ST16)
    @Serializable object StoragePairing : Route()
    // The files of this phone come into its network's storage, an export comes back into it, and who keeps a copy of it
    @Serializable object StorageJoin : Route()
    @Serializable object StorageBringBack : Route()
    @Serializable object StorageCopies : Route()
    @Serializable object OldVersions : Route()
    @Serializable object UnsentChanges : Route()
    @Serializable object Takeout : Route()
    // [planId]: the plan, an Sdk.SidecarStorageMovePlan*, that it was opened to move the storage to
    @Serializable data class StorageMove(val planId: String = "") : Route()
    // The first run of Burner, Bot and Storage on the account's first device, from every page that waits for it
    @Serializable object SetUp : Route()
    // A device that waits to be let into its network: the number to compare, and the person's recovery code
    @Serializable object Waiting : Route()
    // The free plan's storage from an export and the 12 words, from the set-up page and from every page that waits for it
    @Serializable object RestoreExport : Route()
    // The ways back for a device that lost its keys, and back to the old device once it started new (DESIGN.md 5.9)
    @Serializable object LostKeys : Route()
    // sidecarId: of the kept device that a row of Storage leads to, "" for whichever the recovery code opens
    @Serializable data class TakeBack(val sidecarId: String = "") : Route()
    // The cloud setup wizard's first screen (CL1), from B10's indexer setup,
    // ST6's store indexer or T3's remote harness: entry is a CloudEntry's name,
    // key a machine it goes on making. CL10: the machines, with key's open
    @Serializable data class CloudSetup(val entry: String, val key: String = "") : Route()
    @Serializable data class CloudMachines(val key: String = "") : Route()
    // Account -> Settings -> Rate URnetwork: the feedback survey, which leaves
    // the tab bar in the shell (Q-UI-16)
    @Serializable object RateUrnetwork : Route()
    // the Burner and Bot beta's, in the Play testing build alone
    // (ui/account/beta): Account › Beta, and the Burner and Bot tabs'
    // explainer while the account is offered the beta and not in it
    @Serializable object Beta : Route()
    @Serializable object BetaBurner : Route()
    @Serializable object BetaBot : Route()
}

// Set on the upgrade destination's saved state when a start connect blocked by
// insufficient balance opened it (see upgradeShowsFreeRefresh). Route.Upgrade
// stays an object, so Route.fromString keeps resolving it.
const val UPGRADE_OPENED_BY_BALANCE_BLOCK = "upgrade_opened_by_balance_block"

// Set on the upgrade destination's saved state by its opener (navigateToUpgrade):
// where the paywall was opened from (Sdk.PaywallEntryPoint*) and, for a Pro
// feature gate, the feature (Sdk.PaywallFeature*). The destination marks
// UPGRADE_PAYWALL_SHOWN once it sent its paywall.shown, so a recreated or
// returned-to screen does not send another.
const val UPGRADE_ENTRY_POINT = "upgrade_entry_point"
const val UPGRADE_FEATURE = "upgrade_feature"
const val UPGRADE_PAYWALL_SHOWN = "upgrade_paywall_shown"
// Marked once a free plan's out-of-data screen issued the welcome offer and
// sent its upsell.out_of_data.shown (owner D2), for the same reason.
const val UPGRADE_OUT_OF_DATA_SHOWN = "upgrade_out_of_data_shown"

/**
 * Opens the upgrade screen from [entryPoint] (Sdk.PaywallEntryPoint*; for
 * Sdk.PaywallEntryPointFeatureGate, [feature] is the Sdk.PaywallFeature* it is
 * about), which its paywall.shown names. Every upgrade entry opens it here.
 */
fun NavController.navigateToUpgrade(entryPoint: String, feature: String = "") {
    navigate(Route.Upgrade)
    currentBackStackEntry?.savedStateHandle?.let { state ->
        state[UPGRADE_ENTRY_POINT] = entryPoint
        state[UPGRADE_FEATURE] = feature
    }
}

// Set on the Route.Upgrade destination's saved state when the low-data
// banner's Get Pro opened it: the same entry point and offer as running out
// (owner D2), but not the out-of-data moment, so no upsell.out_of_data.*
// events (parity P1; alert.data_low.shown covers the banner).
const val UPGRADE_OPENED_BY_LOW_DATA = "upgrade_opened_by_low_data"

/** Opens the upgrade screen for the low-data banner's Get Pro (DataPlanAlertNotices). */
fun NavController.navigateToUpgradeForLowData() {
    navigateToUpgrade(com.bringyour.sdk.Sdk.PaywallEntryPointOutOfData)
    currentBackStackEntry?.savedStateHandle?.set(UPGRADE_OPENED_BY_LOW_DATA, true)
}

/**
 * Opens the upgrade screen for a start connect blocked by insufficient
 * balance: the screen then leads with when the free data refreshes and offers
 * Wait for refresh.
 */
fun NavController.navigateToUpgradeForBalanceBlock() {
    navigateToUpgrade(com.bringyour.sdk.Sdk.PaywallEntryPointOutOfData)
    currentBackStackEntry?.savedStateHandle?.set(UPGRADE_OPENED_BY_BALANCE_BLOCK, true)
}

// Set on the Settings destination's saved state when the one-time
// product-updates prompt opened it (ReengagePrompts): the screen lands on the
// product-updates row, and a tick turned on during that visit records the
// prompt as where (Sdk.ProductUpdatesSurfacePrompt). Route.Settings stays an
// object, so Route.fromString keeps resolving it.
const val SETTINGS_OPENED_BY_PRODUCT_UPDATES_PROMPT = "settings_opened_by_product_updates_prompt"

/**
 * Opens account Settings for the product-updates prompt's Open Settings. Call
 * it with the account tab selected. The account stack it restores may already
 * end on Settings: that one lands on the row, rather than a second Settings on
 * top of it.
 */
fun NavController.navigateToSettingsForProductUpdatesPrompt() {
    navigate(Route.Settings) {
        launchSingleTop = true
    }
    currentBackStackEntry?.savedStateHandle?.set(SETTINGS_OPENED_BY_PRODUCT_UPDATES_PROMPT, true)
}


/**
 * The app's tabs. Which of them the bar shows, in what order and what a tap
 * does is the sdk's shell controller's (ui/shell/ShellUi.kt): the four the
 * app always had, or the sidecar's five.
 */
enum class TopLevelScaffoldRoutes(
    // Burner's and Bot's are one drawing, which its tint shows as selected (DESIGN-ICON.md)
    val selectedIcon: Int,
    val unselectedIcon: Int,
    // the tab's name: read out for the icon-only bar of today's four tabs,
    // shown under the icon in the five-tab shell (Q-UI-18)
    @StringRes val descriptionId: Int,
    // how the device tests find the tab; never shown or read out
    val testTag: String,
    val route: Route,
    // the sdk's ids of the tab's place and of the first screen it draws
    val tabId: String,
    val screenId: String,
    // the tab's first screen, which a tap on the selected tab returns to
    val root: Route = route,
) {
    CONNECT_CONTAINER(
        R.drawable.main_nav_globe_filled,
        R.drawable.main_nav_globe,
        R.string.connect,
        "acceptance.nav.connect",
        route = Route.ConnectContainer,
        tabId = "connect",
        screenId = "connect",
        root = Route.Connect,
    ),
    ACCOUNT_CONTAINER(
        R.drawable.main_nav_user_filled,
        R.drawable.main_nav_user,
        R.string.account,
        "acceptance.nav.account",
        route = Route.AccountContainer,
        tabId = "account",
        screenId = "account",
        root = Route.Account,
    ),
    LEADERBOARD(
        R.drawable.main_nav_user_filled,
        R.drawable.main_nav_user,
        R.string.leaderboard,
        "acceptance.nav.leaderboard",
        route = Route.Leaderboard,
        tabId = "leaderboard",
        screenId = "leaderboard",
    ),
    SUPPORT(
        R.drawable.main_nav_chat_filled,
        R.drawable.main_nav_chat,
        R.string.support,
        "acceptance.nav.support",
        route = Route.Support,
        tabId = "support",
        screenId = "survey",
    ),
    // the five-tab shell's tabs that today's four do not have
    BURNER_CONTAINER(
        R.drawable.main_nav_burner,
        R.drawable.main_nav_burner,
        R.string.tab_burner,
        "acceptance.nav.burner",
        route = Route.BurnerContainer,
        tabId = "burner",
        screenId = "burner",
        root = Route.BurnerHome,
    ),
    BOT_CONTAINER(
        R.drawable.main_nav_bot,
        R.drawable.main_nav_bot,
        R.string.tab_bot,
        "acceptance.nav.bot",
        route = Route.BotContainer,
        tabId = "bot",
        screenId = "bot",
        root = Route.BotHome,
    ),
    // Support as the conversation with support (S1), where today's Support
    // tab is the feedback survey
    SUPPORT_CONVERSATION(
        R.drawable.main_nav_chat_filled,
        R.drawable.main_nav_chat,
        R.string.support,
        "acceptance.nav.support_conversation",
        route = Route.SupportConversation,
        tabId = "support",
        screenId = "support_conversation",
    ),
    // early access's Burner and Bot: the same icons and names, the explainer in place of the tab's screens
    BETA_BURNER(
        R.drawable.main_nav_burner,
        R.drawable.main_nav_burner,
        R.string.tab_burner,
        "acceptance.nav.beta_burner",
        route = Route.BetaBurner,
        tabId = "burner",
        screenId = "burner_explainer",
    ),
    BETA_BOT(
        R.drawable.main_nav_bot,
        R.drawable.main_nav_bot,
        R.string.tab_bot,
        "acceptance.nav.beta_bot",
        route = Route.BetaBot,
        tabId = "bot",
        screenId = "bot_explainer",
    ),
}