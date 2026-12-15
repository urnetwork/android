package com.bringyour.network.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.navigation.NavController
import com.bringyour.network.DeviceManager
import com.bringyour.network.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import kotlinx.serialization.Serializable

@HiltViewModel
class MainNavViewModel @Inject constructor(
    deviceManager: DeviceManager,
): ViewModel() {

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

/**
 * The route a navigation destination's route string names, or null. It reads
 * Route's subclasses through kotlin-reflect, which can fail to load its own
 * metadata on a device (Play Android vitals, 60 days to 12-01:
 * IllegalStateException in Route.fromString): the route is then unknown, as
 * for a string that names none, rather than a crash.
 */
private fun routeFromString(route: String): Route? = runCatching {
    Route::class.sealedSubclasses.firstOrNull {
        route.contains(it.qualifiedName.toString())
    }?.objectInstance
}.getOrNull()

@Serializable
sealed class IntroRoute {
    companion object {
        fun fromString(route: String): Route? = routeFromString(route)
    }

    @Serializable object IntroductionInitial: Route()
    @Serializable object IntroductionUsageBar: Route()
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
    @Serializable object Account : Route()
    @Serializable object Support : Route()
    @Serializable object Profile : Route()
    // Account -> Sessions: the account's sign-ins, with sign out
    @Serializable object Sessions : Route()
    // Account -> API keys: the network's API keys, with create and delete
    @Serializable object ApiKeys : Route()
    @Serializable object Settings : Route()
    // Settings -> Manage devices, and the client limit notice's Manage devices:
    // the network's devices, each removable to free a slot (ManageDevicesScreen)
    @Serializable object ManageDevices : Route()
    @Serializable object Earnings : Route()
    // Earnings › Top 200 › Sign fleet binding (also opened by ur://top200/sign)
    @Serializable object Top200Sign : Route()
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


enum class TopLevelScaffoldRoutes(
    val selectedIcon: Int,
    val unselectedIcon: Int,
    // the tab's name for screen readers, since the bar shows only icons
    @StringRes val descriptionId: Int,
    // how the device tests find the tab; never shown or read out
    val testTag: String,
    val route: Route
) {
    CONNECT_CONTAINER(
        R.drawable.main_nav_globe_filled,
        R.drawable.main_nav_globe,
        R.string.connect,
        "acceptance.nav.connect",
        route = Route.ConnectContainer
    ),
    ACCOUNT_CONTAINER(
        R.drawable.main_nav_user_filled,
        R.drawable.main_nav_user,
        R.string.account,
        "acceptance.nav.account",
        route = Route.AccountContainer
    ),
    LEADERBOARD(
        R.drawable.main_nav_user_filled,
        R.drawable.main_nav_user,
        R.string.leaderboard,
        "acceptance.nav.leaderboard",
        route = Route.Leaderboard
    ),
    SUPPORT(
        R.drawable.main_nav_chat_filled,
        R.drawable.main_nav_chat,
        R.string.support,
        "acceptance.nav.support",
        route = Route.Support
    )
}