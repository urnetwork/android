package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.bridge.BridgeActions
import com.bringyour.network.ui.account.bridge.BridgeDeviceUi
import com.bringyour.network.ui.account.bridge.BridgeDevicesFrame
import com.bringyour.network.ui.account.bridge.BridgeEndpointsFrame
import com.bringyour.network.ui.account.bridge.BridgeEntryFrame
import com.bringyour.network.ui.account.bridge.BridgeEntryUi
import com.bringyour.network.ui.account.bridge.BridgeLiveUi
import com.bringyour.network.ui.account.bridge.BridgeLocalUi
import com.bringyour.network.ui.account.bridge.BridgePortUi
import com.bringyour.network.ui.account.bridge.BridgeRouteUi
import com.bringyour.network.ui.account.bridge.BridgeRuleUi
import com.bringyour.network.ui.account.bridge.BridgeSaveContent
import com.bringyour.network.ui.account.bridge.BridgeSavePart
import com.bringyour.network.ui.account.bridge.BridgeSaveUi
import com.bringyour.network.ui.account.bridge.BridgeSignInActions
import com.bringyour.network.ui.account.bridge.BridgeSignInFrame
import com.bringyour.network.ui.account.bridge.BridgeSignInUi
import com.bringyour.network.ui.account.bridge.BridgeUi
import com.bringyour.network.ui.account.connected.ConnectedAppsActions
import com.bringyour.network.ui.account.connected.ConnectedAppsFrame
import com.bringyour.network.ui.account.connected.ConnectedAppsUi
import com.bringyour.network.ui.account.connected.ConnectedSiteFrame
import com.bringyour.network.ui.account.connected.ConnectedSiteUi
import com.bringyour.network.ui.components.LoginMode
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import java.time.YearMonth
import org.junit.Test
import org.robolectric.annotation.Config

/** The Bridge's pages and Connected apps under the Account tab, each drawn from made-up state. */
class BridgeScreenshotTest : ScreenshotTest() {
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactDevices() = capture("bridge-devices-compact", Route.Bridge) { BridgeDevicesFrame(bridge(), host, actions, onBack = {}) }

    // the disclosure waits: it is asked for over the devices, never in their place
    @Test
    @Config(qualifiers = WindowSizes.MEDIUM)
    fun mediumDevicesBeforeLiveUpdates() = capture("bridge-devices-review-medium", Route.Bridge) {
        BridgeDevicesFrame(
            bridge().copy(live = BridgeLiveUi(Sdk.SidecarBridgeLiveReview, null, canAcknowledge = false, working = false, failed = false)),
            host,
            actions,
            onBack = {},
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactThisDevice() = capture("bridge-device-compact", Route.Bridge) {
        BridgeEndpointsFrame(
            bridge().copy(
                device = thisDevice,
                local = BridgeLocalUi(
                    "this", hidden = false, unconfirmed = false,
                    ports = listOf(BridgePortUi("tcp/5000", "tcp", 5000, hidden = true, label = "Notes", description = "")),
                ),
            ),
            host,
            actions,
            onBack = {},
        )
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun compactBlockedEndpointLargeTextRtl() = capture("bridge-blocked-large-rtl", Route.Bridge) {
        BridgeEntryFrame(
            bridge().copy(
                entry = blocked,
                rule = BridgeRuleUi(
                    content, "plan", fix = "", unplannedId = "", rule = "group:members -> tag:build:22",
                    ownCount = 2, memberCount = 5, taggedCount = 0, canAdd = true, stepId = "",
                ),
            ),
            host,
            actions,
            onBack = {},
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedVisitorSignIn() = capture("bridge-sign-in-expanded", Route.Bridge) {
        BridgeSignInFrame(
            BridgeSignInUi(
                content, "notes.example.test", canEditRules = true, fixedId = "", signInOn = true,
                audienceId = Sdk.SidecarBridgeAudienceInvited, visitorsPayId = Sdk.SidecarBridgePayOff,
                routes = listOf(
                    BridgeRouteUi("/", Sdk.SidecarBridgeRouteRequired, fixed = true),
                    BridgeRouteUi("/about", Sdk.SidecarBridgeRoutePublic, fixed = false),
                ),
                invites = listOf("sam@example.test"),
                routeErrorId = "", inviteErrorId = "", edited = true, canSave = true, editDropped = false, save = null,
            ),
            host,
            object : BridgeSignInActions {},
            onBack = {},
        )
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactConnectedApps() = capture("connected-apps-compact", Route.ConnectedApps) {
        ConnectedAppsFrame(
            ConnectedAppsUi(
                content,
                window(
                    listOf(
                        site("shop.example.test", Sdk.SidecarConnectedAppsPaying, paying = true),
                        site("notes.example.test", Sdk.SidecarConnectedAppsSignIns, paying = false),
                    ),
                ),
                showSearch = false, query = "", siteKey = "", site = null, change = null,
            ),
            host,
            object : ConnectedAppsActions {},
            onBack = {},
        )
    }

    // A5: one site, with what it may charge and what it used
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactConnectedSite() = capture("connected-apps-site-compact", Route.ConnectedApps) {
        ConnectedSiteFrame(site("shop.example.test", Sdk.SidecarConnectedAppsPaying, paying = true), busy = false, object : ConnectedAppsActions {})
    }

    // BR5: a save whose second part waits for the person at the publishing device
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactSaveParts() = capture("bridge-save-parts-compact", Route.Bridge) {
        BridgeSaveContent(
            BridgeSaveUi(
                1, Sdk.SidecarBridgeSaveApproval, endsCharges = false, approvalId = "",
                parts = listOf(
                    BridgeSavePart(Sdk.SidecarBridgePartInvites, Sdk.SidecarBridgeStepDone),
                    BridgeSavePart(Sdk.SidecarBridgePartRoutes, Sdk.SidecarBridgeSaveApproval),
                    BridgeSavePart(Sdk.SidecarBridgePartSignIn, Sdk.SidecarBridgePartLeft),
                ),
            ),
            object : BridgeSignInActions {},
        )
    }

    private val host = SidecarHostState.Online
    private val content = PageRead(KitShown(KitBody.Content))
    private val actions = object : BridgeActions {}

    // long enough ago that its words don't change while the test runs
    private val hour = System.currentTimeMillis() - 90 * 60 * 1000

    private val thisDevice = BridgeDeviceUi(
        "this", "Phone", "phone", "100.64.0.1", "this_device", Sdk.SidecarBridgeStatusOk,
        updatedMillis = 0, truncated = false, offerCount = 1, offersNothing = false,
    )
    private val blocked = entry("ssh", Sdk.SidecarBridgeSectionServices, "ssh", 22, "100.64.0.2:22", "blocked")

    private fun entry(key: String, section: String, kind: String, port: Long, address: String, badge: String) = BridgeEntryUi(
        key = key, version = 1, group = section, deviceId = "build", deviceName = "Build server", kindId = kind, protoId = "tcp",
        port = port, address = address, privateName = "", name = "", description = "", destination = "", untilMillis = 0,
        audienceId = "", addressUncertain = false, badgeId = badge, rule = "", canAskAccess = false, canCopy = true,
        canOpen = badge == "reachable", canSignIn = false,
    )

    private fun bridge() = BridgeUi(
        read = content,
        networkName = "Example Team",
        block = "100.64.0.0/22",
        ownListsOnly = false,
        subnetsIncomplete = false,
        live = BridgeLiveUi(Sdk.SidecarBridgeLiveOn, null, canAcknowledge = false, working = false, failed = false),
        endpointCount = 3,
        showDeviceSearch = false,
        showEndpointSearch = false,
        query = "",
        devices = window(
            listOf(
                thisDevice,
                BridgeDeviceUi(
                    "build", "Build server", "build", "100.64.0.2", "tagged", Sdk.SidecarBridgeStatusOk,
                    updatedMillis = 0, truncated = false, offerCount = 2, offersNothing = false,
                ),
                BridgeDeviceUi(
                    "laptop", "", "laptop", "100.64.0.3", "own", Sdk.SidecarBridgeStatusOffline,
                    updatedMillis = 0, truncated = false, offerCount = 0, offersNothing = false,
                ),
            ),
        ),
        filterId = "",
        filters = emptyList(),
        endpointsEmpty = false,
        endpoints = window(
            listOf(
                entry("web", Sdk.SidecarBridgeSectionServices, "socket", 8080, "100.64.0.1:8080", "reachable"),
                entry("map", Sdk.SidecarBridgeSectionForwards, "forward", 5432, "100.64.0.1:5432", "listed"),
            ),
        ),
        device = null,
        local = null,
        entry = null,
        rule = null,
        use = null,
        change = null,
    )

    private fun site(address: String, section: String, paying: Boolean) = ConnectedSiteUi(
        key = "https://$address", group = section, address = address, signedInMillis = hour, deviceName = "Phone",
        paying = paying, refreshing = false, byteCount = 120_000_000, usageMonth = if (paying) YearMonth.of(2026, 12) else null,
        canRevoke = paying, canForget = true,
    )

    private fun <R : KitRowValue> window(rows: List<R>) = KitWindow(rows, KitNewest.First)

    private fun capture(name: String, route: Route, page: @Composable () -> Unit) {
        viewModels.account.setLoginMode(LoginMode.Authenticated)
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) {
                AccountListDetail(
                    viewModels,
                    chosenRoute = route,
                    sidecarRows = shellAccountRows,
                    detail = page,
                )
            }
        }
        compose.captureWindow(name)
    }
}
