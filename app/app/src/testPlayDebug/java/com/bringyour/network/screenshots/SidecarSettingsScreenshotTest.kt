package com.bringyour.network.screenshots

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.GuestSettings
import com.bringyour.network.ui.settings.SidecarSettings
import com.bringyour.network.ui.settings.SidecarSettingsLinks
import com.bringyour.network.ui.settings.approvals.ApprovalDetail
import com.bringyour.network.ui.settings.approvals.ApprovalEvent
import com.bringyour.network.ui.settings.approvals.ApprovalField
import com.bringyour.network.ui.settings.approvals.ApprovalRow
import com.bringyour.network.ui.settings.approvals.ApprovalsActions
import com.bringyour.network.ui.settings.approvals.ApprovalsFrame
import com.bringyour.network.ui.settings.approvals.ApprovalsUi
import com.bringyour.network.ui.settings.automaticapprovals.AutoApprovalReview
import com.bringyour.network.ui.settings.automaticapprovals.AutoApprovalsActions
import com.bringyour.network.ui.settings.automaticapprovals.AutoApprovalsFrame
import com.bringyour.network.ui.settings.automaticapprovals.AutoApprovalsUi
import com.bringyour.network.ui.settings.automaticapprovals.AutoApproved
import com.bringyour.network.ui.settings.connections.ConnectService
import com.bringyour.network.ui.settings.connections.Connection
import com.bringyour.network.ui.settings.connections.ConnectionEnding
import com.bringyour.network.ui.settings.connections.ConnectionFeature
import com.bringyour.network.ui.settings.connections.ConnectionsActions
import com.bringyour.network.ui.settings.connections.ConnectionsFrame
import com.bringyour.network.ui.settings.connections.ConnectionsUi
import com.bringyour.network.ui.settings.devices.OtherDevice
import com.bringyour.network.ui.settings.devices.OtherDevicesActions
import com.bringyour.network.ui.settings.devices.OtherDevicesFrame
import com.bringyour.network.ui.settings.devices.OtherDevicesUi
import com.bringyour.network.ui.settings.devices.RevocationUi
import com.bringyour.network.ui.settings.devices.RevokeLine
import com.bringyour.network.ui.settings.disclosures.DisclosureDetail
import com.bringyour.network.ui.settings.disclosures.DisclosureRow
import com.bringyour.network.ui.settings.disclosures.DisclosureUi
import com.bringyour.network.ui.settings.disclosures.DisclosuresActions
import com.bringyour.network.ui.settings.disclosures.DisclosuresFrame
import com.bringyour.network.ui.settings.disclosures.DisclosuresUi
import com.bringyour.network.ui.settings.privacy.PriorCopy
import com.bringyour.network.ui.settings.privacy.PrivacyActions
import com.bringyour.network.ui.settings.privacy.PrivacyEntry
import com.bringyour.network.ui.settings.privacy.PrivacyFrame
import com.bringyour.network.ui.settings.privacy.PrivacyUi
import com.bringyour.network.ui.settings.privacy.SavedSecret
import com.bringyour.network.ui.shell.ShellRow
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

// in an earlier year, so that a time is drawn as its whole date
private const val AT = 1_735_819_200_000L

private const val RIGHT_TO_LEFT = "ar-rEG-ldrtl-" + WindowSizes.COMPACT

/**
 * The sidecar's pages in Settings, drawn from fixed states: pending approvals,
 * automatic approvals, disclosures, other devices, connected services and privacy. The list alone in the
 * compact window, an open one there in its place, and both at the expanded
 * width. What the states mean is their sdk controllers' tests' to cover.
 */
class SidecarSettingsScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun approvals() = draw("settings-approvals-compact") { Approvals(approvals) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun approvalOfADevice() = draw("settings-approval-device-compact") { Approvals(approvals.copy(detail = newDevice)) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun approvalOfAnAct() = draw("settings-approval-act-expanded") { Approvals(approvals.copy(detail = publish)) }

    // it goes on below, so Approve waits, and what it warns of stands over the buttons too
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun approvalLongerThanItsPage() = draw("settings-approval-long-compact") { Approvals(approvals.copy(detail = longMail)) }

    // in the lowest window with the largest text it still says so, over at least a line of it
    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT, fontScale = 2f)
    fun approvalLongerThanALowPage() = draw("settings-approval-long-large-font-compact-height") { Approvals(approvals.copy(detail = longMail)) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun approvalOfEvents() = draw("settings-approval-events-expanded") { Approvals(approvals.copy(detail = meetings)) }

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT)
    fun approvalOfADeviceRightToLeft() = draw("settings-approval-device-rtl") { Approvals(approvals.copy(detail = newDevice)) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun noApprovalsOffline() = draw("settings-approvals-empty-compact") {
        Approvals(ApprovalsUi(PageRead(KitShown(KitBody.Empty, KitStale.Offline, retry = true)), window(emptyList())))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun automaticApprovals() = draw("settings-auto-approvals-compact") { AutoApprovals(automatic) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun turningOnAutomaticApprovals() = draw("settings-auto-approvals-expanded") {
        AutoApprovals(automatic.copy(modeId = Sdk.SidecarAutoApprovalAsk, review = AutoApprovalReview(1, disclosure, canSave = true)))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun disclosures() = draw("settings-disclosures-compact") { Disclosures(disclosures) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun disclosureToRead() = draw("settings-disclosures-expanded") {
        Disclosures(disclosures.copy(detail = DisclosureDetail(
            1, "person:inference:one", Sdk.SidecarDisclosureGroupPerson, Sdk.SidecarDisclosureNeeded, disclosure, canAcknowledge = true)))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun otherDevices() = draw("settings-devices-compact") { Devices(devices) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun whyADeviceGoes() = draw("settings-device-reason-compact") {
        Devices(devices.copy(revocation = plan.copy(stepId = Sdk.SidecarRevokeStepReason)))
    }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun whatTakingADeviceAwayDoes() = draw("settings-device-plan-expanded") { Devices(devices.copy(revocation = plan)) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun connections() = draw("settings-connections-compact") { Connections(connections) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun connectingAService() = draw("settings-connect-expanded") { Connections(connections.copy(service = calendarService)) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun endingAConnection() = draw("settings-disconnect-compact") {
        Connections(connections.copy(ending = ConnectionEnding(1, "one", "Work calendar", "sam@example.com", listOf("Team", "Home"))))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun privacy() = draw("settings-privacy-compact") { Privacy(privacy) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun nothingPrivateYet() = draw("settings-privacy-empty-compact") { Privacy(PrivacyUi()) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun privacyWide() = draw("settings-privacy-expanded") { Privacy(privacy) }

    /** The sidecar's part of Settings, without the app's own rows around it. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun settingsRows() = draw("settings-compact") {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) { SidecarSettings(SidecarSettingsLinks(settingRows) {}) }
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun guestSettings() = draw("settings-guest-compact") {
        GuestSettings(SidecarSettingsLinks(settingRows) {}, onCreateAccount = {}, onRate = {}, onBack = {})
    }

    private fun draw(name: String, page: @Composable () -> Unit) {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) { page() } }
        compose.captureWindow(name)
    }

    @Composable
    private fun Approvals(ui: ApprovalsUi) = ApprovalsFrame(ui, SidecarHostState.Online, object : ApprovalsActions {}, onBack = {})

    @Composable
    private fun AutoApprovals(ui: AutoApprovalsUi) =
        AutoApprovalsFrame(ui, SidecarHostState.Online, object : AutoApprovalsActions {}, onBack = {})

    @Composable
    private fun Disclosures(ui: DisclosuresUi) = DisclosuresFrame(ui, SidecarHostState.Online, object : DisclosuresActions {}, onBack = {})

    @Composable
    private fun Devices(ui: OtherDevicesUi) = OtherDevicesFrame(ui, SidecarHostState.Online, object : OtherDevicesActions {}, onBack = {})

    @Composable
    private fun Connections(ui: ConnectionsUi) = ConnectionsFrame(ui, SidecarHostState.Online, object : ConnectionsActions {}, onBack = {})

    @Composable
    private fun Privacy(ui: PrivacyUi) = PrivacyFrame(ui, canAddKey = true, token = ui, actions = object : PrivacyActions {}, onBack = {})

    private fun <R : KitRowValue> window(rows: List<R>) = KitWindow(rows, KitNewest.First)

    private val privacy = PrivacyUi(
        rewritePending = true,
        entries = listOf(
            PrivacyEntry("1", 0, kind = "Example API key", tail = "4f2a", place = "notes.txt", firstSeenMillis = AT,
                canKeep = true, canRedact = true, canRedactAll = true, recommended = true,
                copies = listOf(PriorCopy(listOf("Example model service"), AT, rotate = true))),
            PrivacyEntry("2", 1, tail = "91cc", place = "terminal", firstSeenMillis = AT, decidedBy = "Sam", decidedMillis = AT, kept = true),
        ),
        saved = listOf(SavedSecret("3", 0, "Home router", "router.example", AT, lastUsedMillis = AT, canErase = true)),
    )

    // every row, as the sdk's settingsRows gives them. The picture has no Model providers: that row waits for the app's own list of them
    private val settingRows = listOf(
        Sdk.SidecarShellGroupApprovals to listOf(
            Sdk.SidecarShellRowPendingApprovals, Sdk.SidecarShellRowAutomaticApprovals, Sdk.SidecarShellRowModelProviders,
        ),
        Sdk.SidecarShellGroupPrivacy to listOf(Sdk.SidecarShellRowPrivacy, Sdk.SidecarShellRowDisclosures),
        Sdk.SidecarShellGroupDevices to listOf(
            Sdk.SidecarShellRowOtherDevices, Sdk.SidecarShellRowConnectedServices, Sdk.SidecarShellRowCalendars,
        ),
        Sdk.SidecarShellGroupAgents to listOf(
            Sdk.SidecarShellRowAgents, Sdk.SidecarShellRowModels, Sdk.SidecarShellRowMemory, Sdk.SidecarShellRowDefaultMentor,
        ),
        Sdk.SidecarShellGroupMore to listOf(
            Sdk.SidecarShellRowProvider, Sdk.SidecarShellRowBlockedLocations, Sdk.SidecarShellRowBalanceCodes, Sdk.SidecarShellRowEmbed,
            Sdk.SidecarShellRowWidgets, Sdk.SidecarShellRowExtenders, Sdk.SidecarShellRowCheckIp, Sdk.SidecarShellRowReview,
        ),
        "" to listOf(Sdk.SidecarShellRowSurvey),
    ).flatMap { (groupId, ids) -> ids.map { ShellRow(it, groupId, enabled = true) } }

    private val content = PageRead(KitShown(KitBody.Content), AT)

    private val approvals = ApprovalsUi(
        read = content,
        rows = window(
            listOf(
                ApprovalRow("a", Sdk.SidecarApprovalKindAdmission, "", "Mara’s laptop", AT),
                ApprovalRow("b", Sdk.SidecarApprovalKindRequest, "publish", "Studio desktop", AT),
                ApprovalRow("c", Sdk.SidecarApprovalKindRequest, "calendar_write", "Studio desktop", AT, eventCount = 3),
                ApprovalRow("d", Sdk.SidecarApprovalKindRequest, "payment", "Studio desktop", AT, refused = true),
            ),
        ),
    )

    private val newDevice = ApprovalDetail(
        version = 1, key = "a", kindId = Sdk.SidecarApprovalKindAdmission, deviceName = "Mara’s laptop", deviceId = "0190-aa",
        atMillis = AT, safetyNumber = "12345 67890 11121 31415\n16171 81920 21222 32425", asksCompare = true,
        offersApprove = true, canDeny = true,
    )

    private val publish = ApprovalDetail(
        version = 1, key = "b", kindId = Sdk.SidecarApprovalKindRequest, actionId = "publish", approvalId = "0190-bb",
        deviceName = "Studio desktop", deviceId = "0190-cc", atMillis = AT, useCount = 1,
        text = "Publish notes.example at port 443",
        fields = listOf(
            ApprovalField(Sdk.SidecarApprovalFieldTarget, "notes.example"),
            ApprovalField(Sdk.SidecarApprovalFieldTainted, "true"),
        ),
        asksPresence = true, offersApprove = true, canApprove = true, canDeny = true,
    )

    private val longMail = publish.copy(
        actionId = "tainted_send",
        text = "Send mail\nTo: billing@example.com\nSubject: Invoice 4417\n\n" + (1..40).joinToString("\n") { "Line $it of a long message" },
        flags = listOf("The address isn’t one that this network has written to."),
    )

    private val meetings = publish.copy(
        actionId = "calendar_write", text = "", useCount = 0, fields = emptyList(), onCount = 3,
        events = (1L..3L).map {
            ApprovalEvent(
                it, on = true, operationId = if (it == 2L) "change" else "add", title = "Planning $it",
                fields = listOf(
                    ApprovalField(Sdk.SidecarApprovalFieldStart, "2027-01-04 10:00", before = if (it == 2L) "2027-01-04 09:00" else "", changes = it == 2L),
                    ApprovalField(Sdk.SidecarApprovalFieldLocation, "Room $it"),
                ),
                flags = if (it == 2L) listOf("The title holds characters that are shown escaped.") else emptyList(),
            )
        },
    )

    private val automatic = AutoApprovalsUi(
        read = content, modeId = Sdk.SidecarAutoApprovalAuto, autoOffered = true, todayCount = 2, canChange = true,
        historyRead = content, historyComplete = false,
        history = window(
            listOf(
                AutoApproved("1", "fetch_unlisted_url", AT, "Studio desktop", reviewText = "Routine"),
                AutoApproved("2", "calendar_write", AT, "Studio desktop", reviewText = "Routine"),
            ),
        ),
    )

    private val disclosure = DisclosureUi(
        version = 1, id = "inference:one", textVersion = 3, textRevision = 1, locale = "en", labelText = "No TEE",
        summary = "What you ask an agent goes to this service.", exposed = listOf("Your messages", "Files the agent opens"),
        privateLines = listOf("Your other files", "Your sign-in"), asksText = "Read this before the first use.", acknowledged = false,
    )

    private val disclosures = DisclosuresUi(
        read = content, networkRead = content,
        rows = window(
            listOf(
                DisclosureRow("person:inference:one", Sdk.SidecarDisclosureGroupPerson, "inference:one", "No TEE",
                    "What you ask an agent goes to this service.", Sdk.SidecarDisclosureNeeded, changed = true),
                DisclosureRow("person:search:one", Sdk.SidecarDisclosureGroupPerson, "search:one", "",
                    "What an agent looks up on the web goes to this service.", Sdk.SidecarDisclosureAcknowledged),
                DisclosureRow("network:enclave:one", Sdk.SidecarDisclosureGroupNetwork, "enclave:one", "",
                    "Work you send to an enclave runs in this region.", Sdk.SidecarDisclosureEarlier),
            ),
        ),
    )

    private val calendarService = ConnectService(
        "calendar", "Example calendar",
        listOf(ConnectionFeature("read", "Read your events", on = true), ConnectionFeature("write", "Add and change events")),
    )

    private val connections = ConnectionsUi(
        read = content, canConnect = true, servicesRead = content, services = listOf(calendarService),
        rows = window(
            listOf(
                Connection("one", "Work calendar", "calendar", "Example calendar", "sam@example.com", Sdk.SidecarConnectionActive,
                    listOf(ConnectionFeature("read", "Read your events", on = true)), connectedAtMillis = AT),
                Connection("two", "Home files", "files", "Example files", "sam@example.com", Sdk.SidecarConnectionRejected),
            ),
        ),
    )

    private val devices = OtherDevicesUi(
        read = content,
        rows = window(
            listOf(
                OtherDevice("1", "Mara’s laptop", Sdk.SidecarDeviceLive, AT, canRevoke = true),
                OtherDevice("2", "Studio desktop", Sdk.SidecarDeviceParked, AT, canRevoke = true),
                OtherDevice("3", "", Sdk.SidecarDeviceRevoked, AT, canRevoke = false),
            ),
        ),
    )

    private val plan = RevocationUi(
        version = 1, deviceKey = "1", deviceName = "Mara’s laptop", stepId = Sdk.SidecarRevokeStepPlan,
        reasonId = Sdk.SidecarRevokeCompromise, heldAtMillis = AT, sinceAtMillis = AT,
        plan = window(
            listOf(
                RevokeLine("p1", Sdk.SidecarRevokeEffectVoid, "evs_share", "", "0190-dd"),
                RevokeLine("p2", Sdk.SidecarRevokeEffectPark, "device", "Studio desktop", "0190-ee"),
                RevokeLine("p3", Sdk.SidecarRevokeEffectKey, "key", "Desk key", "0190-ff", canChoose = true, on = true),
            ),
        ),
        counts = mapOf(
            Sdk.SidecarRevokeEffectVoid to 1L, Sdk.SidecarRevokeEffectPark to 1L, Sdk.SidecarRevokeEffectKey to 1L,
        ),
        signatureCount = 2, asksPresence = true, canRevoke = true,
    )
}
