package com.bringyour.network.screenshots

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.Route
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.bridge.BridgeActions
import com.bringyour.network.ui.account.bridge.BridgeDeviceUi
import com.bringyour.network.ui.account.bridge.BridgeDevicesFrame
import com.bringyour.network.ui.account.bridge.BridgeEnclaveUi
import com.bringyour.network.ui.account.bridge.BridgeEndpointsFrame
import com.bringyour.network.ui.account.bridge.BridgeEntryFrame
import com.bringyour.network.ui.account.bridge.BridgeEntryUi
import com.bringyour.network.ui.account.bridge.BridgeHarnessUi
import com.bringyour.network.ui.account.bridge.BridgeHoldUi
import com.bringyour.network.ui.account.bridge.BridgeInternetChoices
import com.bringyour.network.ui.account.bridge.BridgeInternetUi
import com.bringyour.network.ui.account.bridge.BridgeLiveUi
import com.bringyour.network.ui.account.bridge.BridgeLocalUi
import com.bringyour.network.ui.account.bridge.BridgeNewEnclaveUi
import com.bringyour.network.ui.account.bridge.BridgePortUi
import com.bringyour.network.ui.account.bridge.BridgeRouteUi
import com.bringyour.network.ui.account.bridge.BridgeSessions
import com.bringyour.network.ui.account.bridge.BridgeRuleUi
import com.bringyour.network.ui.account.bridge.BridgeSaveContent
import com.bringyour.network.ui.account.bridge.BridgeSavePart
import com.bringyour.network.ui.account.bridge.BridgeSaveUi
import com.bringyour.network.ui.account.bridge.BridgeSignInActions
import com.bringyour.network.ui.account.bridge.BridgeSignInFrame
import com.bringyour.network.ui.account.bridge.BridgeSignInUi
import com.bringyour.network.ui.account.bridge.BridgeUi
import com.bringyour.network.ui.account.bridge.InternetChoice
import com.bringyour.network.ui.account.bridge.InternetWay
import com.bringyour.network.ui.account.connected.ConnectedAppsActions
import com.bringyour.network.ui.account.connected.ConnectedAppsFrame
import com.bringyour.network.ui.account.connected.ConnectedAppsUi
import com.bringyour.network.ui.account.connected.ConnectedSiteFrame
import com.bringyour.network.ui.account.connected.ConnectedSiteUi
import com.bringyour.network.ui.components.LoginMode
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config
import com.bringyour.network.ui.account.bridge.DirectLinksUi
import com.bringyour.network.ui.account.connected.ApplicationFrame
import com.bringyour.network.ui.account.connected.ApplicationUi
import com.bringyour.network.ui.account.connected.ApplicationsActions
import com.bringyour.network.ui.account.connected.ApplicationsFrame
import com.bringyour.network.ui.account.connected.ApplicationsUi

/** The Bridge's pages and Connected apps under the Account tab, each drawn from made-up state. */
class BridgeScreenshotTest : ScreenshotTest() {
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactDevices() = capture("bridge-devices-compact", Route.Bridge) {
        BridgeDevicesFrame(bridge(), host, actions, onBack = {}, direct = DirectLinksUi(content, on = true, canChange = true, isFixed = false, errorId = ""))
    }

    // what is on each device, an enclave that starts, and a new one on the terms of the last
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactEnclaves() = capture("bridge-enclaves-compact", Route.Bridge) { BridgeDevicesFrame(enclaves(), host, actions, onBack = {}) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactEnclave() = capture("bridge-enclave-compact", Route.Bridge) {
        BridgeEndpointsFrame(
            enclaves().copy(
                device = enclaves().devices.rows.last(),
                harnesses = listOf(
                    BridgeHarnessUi("own", statusId = "working", sessionCount = 3, tierId = Sdk.SidecarModelTierEnterprise, openId = Sdk.SidecarBridgeOpenAgents),
                    BridgeHarnessUi("codex", "Codex", "Review release notes", Sdk.SidecarBridgeHarnessWaiting, tierId = Sdk.SidecarModelTierNotPrivate, openId = Sdk.SidecarBridgeOpenAttached),
                    twoSessions,
                ),
                enclave = BridgeEnclaveUi(
                    "e1", stateId = Sdk.SidecarBridgeEnclaveRunning, machine = "4 vCPU, 8 GB", sellerName = "Example Cloud", tierId = Sdk.SidecarModelTierLight,
                    hourNanoUsd = 120_000_000, canStop = true, canDelete = true, deleteLosesWork = true, internet = internet,
                ),
            ),
            host,
            actions,
            onBack = {},
        )
    }

    // it changes: what it has now stands at the end, and what was chosen in the line under it
    private val internet = BridgeInternetUi(
        now = InternetWay(Sdk.SidecarBridgeInternetAuto), chosen = InternetWay(Sdk.SidecarBridgeInternetNone),
        reasonId = Sdk.SidecarBridgeInternetChanging, canChange = true,
        choices = listOf(
            InternetChoice("a", InternetWay(Sdk.SidecarBridgeInternetAuto)),
            InternetChoice("x", InternetWay(Sdk.SidecarBridgeInternetExit, "Studio desktop"), available = false, whyNotId = Sdk.SidecarBridgeInternetPolicy),
            InternetChoice("n", InternetWay(Sdk.SidecarBridgeInternetNone), chosen = true),
            InternetChoice("d", InternetWay(Sdk.SidecarBridgeInternetDirect), available = false, whyNotId = Sdk.SidecarBridgeInternetAfterInput),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactEnclaveInternet() = capture("bridge-enclave-internet-compact", Route.Bridge) {
        Column { KitSheetContent(stringResource(R.string.approval_field_internet)) { BridgeInternetChoices(internet) {} } }
    }

    private val twoSessions = BridgeHarnessUi(
        "claude", "Claude Code", statusId = "working", sessionCount = 2, openId = Sdk.SidecarBridgeOpenSessions,
        sessions = listOf(
            BridgeHarnessUi("claude:1", "Claude Code", "website", "working", openId = Sdk.SidecarBridgeOpenAttached),
            BridgeHarnessUi("claude:2", "Claude Code", "release-notes", Sdk.SidecarBridgeHarnessWaiting, openId = Sdk.SidecarBridgeOpenAttached),
        ),
    )

    // a connected harness with more than one session has them over the page
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactSessions() = capture("bridge-harness-sessions-compact", Route.Bridge) { BridgeSessions("claude", listOf(twoSessions), onOpen = {}, onClose = {}) }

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

    // a wide page has both lists, each with its own search
    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun expandedDevicesBesideOne() = capture("bridge-devices-beside-expanded", Route.Bridge) {
        Beside(searched().copy(devicesQuery = "Build", query = "8080"), actions)
    }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun eachListIsSearchedAlone() {
        val asked = mutableListOf<String>()
        var ui by mutableStateOf(searched())
        val searching = object : BridgeActions {
            override fun searchDevices(query: String) {
                asked += "devices $query"
            }

            override fun searchEndpoints(query: String) {
                asked += "endpoints $query"
            }
        }
        compose.setContent { URNetworkTheme { Beside(ui, searching) } }
        val devices = compose.onNodeWithContentDescription("Search devices")
        val endpoints = compose.onNodeWithContentDescription("Search names, ports and addresses")
        endpoints.performTextInput("80")
        devices.performTextInput("Build")
        assertEquals(listOf("endpoints 80", "devices Build"), asked)
        // another device's endpoints start with an empty search, and the devices keep theirs
        ui = ui.copy(device = ui.devices.rows.last())
        compose.waitForIdle()
        assertEquals(listOf("Build", ""), listOf(devices.typed(), endpoints.typed()))
    }

    private fun SemanticsNodeInteraction.typed() = fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    @Composable
    private fun Beside(ui: BridgeUi, actions: BridgeActions) = KitPanes(
        detail = { BridgeEndpointsFrame(ui, host, actions, onBack = {}) },
        onCloseDetail = {},
    ) { BridgeDevicesFrame(ui, host, actions, onBack = {}) }

    private fun searched() = bridge().copy(showDeviceSearch = true, showEndpointSearch = true, device = thisDevice)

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

    // a port of the person's own computer, from its own page and from its computer's
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactPortThatCanHaveAPublicName() {
        val opened = mutableListOf<String>()
        val asks = object : BridgeActions {
            override fun openNames(deviceId: String, port: Long?) {
                opened += "$deviceId $port"
            }
        }
        val web = entry("web", Sdk.SidecarBridgeSectionServices, "socket", 8080, "100.64.0.2:8080", "reachable").copy(canPublishName = true)
        val computer = bridge().devices.rows[1].copy(publishNameId = Sdk.SidecarBridgePublishNameCan)
        var ui by mutableStateOf(bridge().copy(device = computer, entry = web))
        var ofPort by mutableStateOf(true)
        capture("bridge-port-public-name-compact", Route.Bridge) {
            if (ofPort) BridgeEntryFrame(ui, host, asks, onBack = {}) else BridgeEndpointsFrame(ui, host, asks, onBack = {})
        }
        val give = ApplicationProvider.getApplicationContext<Context>().getString(R.string.publish_name_give)
        val names = ApplicationProvider.getApplicationContext<Context>().getString(R.string.publish_name_title)
        compose.onNodeWithText(give).performClick()
        ui = ui.copy(entry = web.copy(canPublishName = false))
        compose.onNodeWithText(give).assertDoesNotExist()
        ofPort = false
        compose.onNodeWithText(names).performClick()
        // an enclave says why not, and another person's device says nothing of it
        ui = ui.copy(device = computer.copy(publishNameId = Sdk.SidecarBridgePublishNameEnclave))
        compose.onNodeWithText(names, substring = true).assertIsNotEnabled()
        ui = ui.copy(device = computer.copy(publishNameId = ""))
        compose.onNodeWithText(names).assertDoesNotExist()
        assertEquals(listOf("build 8080", "build null"), opened)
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
    fun expandedVisitorSignIn() = capture("bridge-sign-in-expanded", Route.Bridge) { SignIn() }

    // visitors' payments are off, but those of open connections haven't ended: said on the page, with Save and nothing to cancel
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactVisitorPaymentsStillEnding() {
        var saves = 0
        var ui by mutableStateOf(signIn().copy(edited = false, chargesPending = true))
        val saving = object : BridgeSignInActions {
            override fun openSave() {
                saves += 1
            }
        }
        capture("bridge-sign-in-charges-compact", Route.Bridge) { BridgeSignInFrame(ui, host, saving, onBack = {}) }
        val ending = "Visitor payments are still ending. Review and save again to finish."
        compose.onNodeWithText(ending).assertExists()
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle { assertEquals(1, saves) }
        // it has ended: nothing is said, and nothing is left to save
        ui = ui.copy(chargesPending = false)
        compose.waitForIdle()
        compose.onNodeWithText(ending).assertDoesNotExist()
        compose.onNodeWithText("Save").assertDoesNotExist()
    }

    @Composable
    private fun SignIn() = BridgeSignInFrame(signIn(), host, object : BridgeSignInActions {}, onBack = {})

    private fun signIn() = BridgeSignInUi(
        content, "notes.example.test", canEditRules = true, rulesReasonId = "", fixedId = "", signInOn = true,
        audienceId = Sdk.SidecarBridgeAudienceInvited, visitorsPayId = Sdk.SidecarBridgePayOff,
        routes = listOf(
            BridgeRouteUi("/", Sdk.SidecarBridgeRouteRequired, fixed = true),
            BridgeRouteUi("/about", Sdk.SidecarBridgeRoutePublic, fixed = false),
        ),
        invites = listOf("sam@example.test"),
        routeErrorId = "", inviteErrorId = "", edited = true, canSave = true, editDropped = false, chargesPending = false, save = null,
    )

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

    private val allowed get() = ApplicationUi(
        "a", "Notes helper", verified = false, address = "notes.example.test", addressTypeId = Sdk.SidecarApplicationAddressWeb,
        scopeIds = listOf("openid", "offline_access", "mcp:read", "mcp:enclave"), allowedAtMillis = signedIn, renewedAtMillis = signedIn,
        own = true, email = "",
    )

    // what the person let use their account, for a Team's Admin with who allowed each
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactApplications() = capture("applications-compact", Route.Applications) {
        val rows = listOf(allowed, allowed.copy(key = "b", name = "Office", verified = true, own = false, email = "sam@example.test"))
        ApplicationsFrame(ApplicationsUi(content, window(rows)), object : ApplicationsActions {}, onBack = {})
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactApplication() = capture("applications-one-compact", Route.Applications) {
        ApplicationFrame(allowed, busy = false, object : ApplicationsActions {})
    }

    // BR5: a save whose second part waits for the person at the publishing device
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun compactSaveParts() = capture("bridge-save-parts-compact", Route.Bridge) {
        val save = BridgeSaveUi(
            1, Sdk.SidecarBridgeSaveApproval, endsCharges = false, approvalId = "",
            parts = listOf(
                BridgeSavePart(Sdk.SidecarBridgePartInvites, Sdk.SidecarBridgeStepDone),
                BridgeSavePart(Sdk.SidecarBridgePartRoutes, Sdk.SidecarBridgeSaveApproval),
                BridgeSavePart(Sdk.SidecarBridgePartSignIn, Sdk.SidecarBridgePartLeft),
            ),
        )
        DialogOver(page = { SignIn() }) { BridgeSaveContent(save, object : BridgeSignInActions {}) }
    }

    private val host = SidecarHostState.Online
    private val content = PageRead(KitShown(KitBody.Content))
    private val actions = object : BridgeActions {}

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
        devicesQuery = "",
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

    private fun enclaves() = bridge().copy(
        devices = window(
            listOf(
                thisDevice.copy(
                    holds = listOf(BridgeHoldUi(Sdk.SidecarBridgeHoldHarness, "Codex"), BridgeHoldUi(Sdk.SidecarBridgeHoldName, "api.example.net")),
                    holdsMore = 2,
                    goApps = listOf("notes"),
                ),
                BridgeDeviceUi(
                    "enclave:e2", "Work enclave", "", "", "own", "", updatedMillis = 0, truncated = false, offerCount = 0, offersNothing = false,
                    enclaveStateId = Sdk.SidecarBridgeEnclaveStarting, tierId = Sdk.SidecarModelTierLight,
                ),
                BridgeDeviceUi(
                    "enclave:e1", "First enclave", "", "100.64.0.4", "own", Sdk.SidecarBridgeStatusOk,
                    updatedMillis = 0, truncated = false, offerCount = 0, offersNothing = false,
                    holds = listOf(BridgeHoldUi(Sdk.SidecarBridgeHoldHarness)), enclaveStateId = Sdk.SidecarBridgeEnclaveRunning, tierId = Sdk.SidecarModelTierLight,
                ),
            ),
        ),
        newEnclave = BridgeNewEnclaveUi(
            version = 1, oneTap = true, machine = "4 vCPU, 8 GB", sellerName = "Example Cloud", tierId = Sdk.SidecarModelTierLight,
            hourNanoUsd = 120_000_000, monthNanoUsd = 5_000_000_000,
        ),
    )

    // another year's, whose date is drawn the same whenever this runs
    private val signedIn = ZonedDateTime.of(2025, 12, 3, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun site(address: String, section: String, paying: Boolean) = ConnectedSiteUi(
        key = "https://$address", group = section, address = address, signedInMillis = signedIn, deviceName = "Phone",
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
