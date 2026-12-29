package com.bringyour.network.screenshots

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.bringyour.network.sidecar.PasskeyEnd
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.LocalTeamPlan
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.settings.GuestSettings
import com.bringyour.network.ui.settings.SidecarSettings
import com.bringyour.network.ui.settings.SidecarSettingsLinks
import com.bringyour.network.ui.settings.approvals.ApprovalDetail
import com.bringyour.network.ui.settings.approvals.ApprovalEvent
import com.bringyour.network.ui.settings.approvals.ApprovalField
import com.bringyour.network.ui.settings.approvals.ApprovalNote
import com.bringyour.network.ui.settings.approvals.ApprovalPage
import com.bringyour.network.ui.settings.approvals.ApprovalValue
import com.bringyour.network.ui.settings.approvals.ApprovalRow
import com.bringyour.network.ui.settings.approvals.ApprovalsActions
import com.bringyour.network.ui.settings.approvals.ApprovalsFrame
import com.bringyour.network.ui.settings.approvals.ApprovalsUi
import com.bringyour.network.ui.settings.automaticapprovals.AutoApprovalReview
import com.bringyour.network.ui.settings.automaticapprovals.AutoApprovalsActions
import com.bringyour.network.ui.settings.automaticapprovals.AutoApprovalsFrame
import com.bringyour.network.ui.settings.automaticapprovals.AutoApprovalsUi
import com.bringyour.network.ui.settings.automaticapprovals.AutoApproved
import com.bringyour.network.ui.settings.automaticapprovals.SafetyCheckUi
import com.bringyour.network.ui.settings.connections.ConnectService
import com.bringyour.network.ui.settings.connections.Connection
import com.bringyour.network.ui.settings.connections.ConnectionEnding
import com.bringyour.network.ui.settings.connections.ConnectionFeature
import com.bringyour.network.ui.settings.connections.ConnectionReplace
import com.bringyour.network.ui.settings.connections.ConnectionsActions
import com.bringyour.network.ui.settings.connections.ConnectionsFrame
import com.bringyour.network.ui.settings.connections.ConnectionsUi
import com.bringyour.network.ui.settings.connections.ReplacePane
import com.bringyour.network.ui.settings.connections.ReplacesUi
import com.bringyour.network.ui.settings.devices.DeviceLetIn
import com.bringyour.network.ui.settings.devices.OtherDevice
import com.bringyour.network.ui.settings.devices.OtherDevicesActions
import com.bringyour.network.ui.settings.devices.OtherDevicesFrame
import com.bringyour.network.ui.settings.devices.OtherDevicesUi
import com.bringyour.network.ui.settings.devices.RevocationUi
import com.bringyour.network.ui.settings.devices.RevokeLine
import com.bringyour.network.ui.settings.devices.WaitingDevice
import com.bringyour.network.ui.settings.devices.WaitingDevicesUi
import com.bringyour.network.ui.settings.disclosures.DisclosureDetail
import com.bringyour.network.ui.settings.disclosures.DisclosureRow
import com.bringyour.network.ui.settings.disclosures.DisclosureUi
import com.bringyour.network.ui.settings.disclosures.DisclosuresActions
import com.bringyour.network.ui.settings.disclosures.DisclosuresFrame
import com.bringyour.network.ui.settings.disclosures.DisclosuresUi
import com.bringyour.network.ui.settings.privacy.ApprovalKeyActions
import com.bringyour.network.ui.settings.privacy.ApprovalKeyUi
import com.bringyour.network.ui.settings.privacy.OtherApprovalKey
import com.bringyour.network.ui.settings.privacy.Passkeys
import com.bringyour.network.ui.settings.privacy.PriorCopy
import com.bringyour.network.ui.settings.privacy.PrivacyActions
import com.bringyour.network.ui.settings.privacy.PrivacyEntry
import com.bringyour.network.ui.settings.privacy.PrivacyFrame
import com.bringyour.network.ui.settings.privacy.PrivacyUi
import com.bringyour.network.ui.settings.privacy.SavedSecret
import com.bringyour.network.ui.settings.skills.MissingCommands
import com.bringyour.network.ui.settings.skills.OwnSkill
import com.bringyour.network.ui.settings.skills.SkillLibraryActions
import com.bringyour.network.ui.settings.skills.SkillLibraryFrame
import com.bringyour.network.ui.settings.skills.SkillLibraryUi
import com.bringyour.network.ui.shell.ShellRow
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config
import com.bringyour.network.ui.settings.privacy.TeamRecordFlag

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
    @Config(qualifiers = WindowSizes.COMPACT)
    fun approvalOfAMail() = draw("settings-approval-mail-compact") { Approvals(approvals.copy(detail = mail)) }

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT)
    fun approvalOfAMailRightToLeft() = draw("settings-approval-mail-rtl") { Approvals(approvals.copy(detail = mail)) }

    // a newer version made it, and holds something that this one can't show
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun approvalOfANewerVersion() = draw("settings-approval-newer-compact") {
        val page = ApprovalPage(
            fields = listOf(ApprovalField("postage", "2 stamps", name = "Postage")),
            reasons = listOf(ApprovalNote("", id = "request_newer")),
        )
        Approvals(approvals.copy(detail = mail.copy(actionId = "letter_send", text = "letter_send with 2 stamps", page = page, offersApprove = false, canApprove = false)))
    }

    @Test
    @Config(qualifiers = RIGHT_TO_LEFT)
    fun approvalOfADeviceRightToLeft() = draw("settings-approval-device-rtl") { Approvals(approvals.copy(detail = newDevice)) }

    // a recovery says whose code it was, what becomes of it, who can stop it, and from when its device can get in
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun recoveryByMyCode() = draw("settings-approval-recovery-mine-compact") { Recovery(recovery("does_recover_owner", mine = true)) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun recoveryByMyCodeInAWideWindow() = draw("settings-approval-recovery-mine-expanded") { Recovery(recovery("does_recover_owner", mine = true)) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun recoveryByAnOwnersCode() = draw("settings-approval-recovery-owner-compact") { Recovery(recovery("does_recover_owner")) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun recoveryByAnOwnersCodeInAWideWindow() = draw("settings-approval-recovery-owner-expanded") { Recovery(recovery("does_recover_owner")) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun recoveryByAnOwnersCodeThatNeedsASignature() = draw("settings-approval-recovery-cosign-compact") { Recovery(recovery("does_recover_cosign")) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun recoveryByAnOwnersCodeThatNeedsASignatureInAWideWindow() = draw("settings-approval-recovery-cosign-expanded") { Recovery(recovery("does_recover_cosign")) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun recoveryByAnotherPersonsCode() = draw("settings-approval-recovery-signed-compact") { Recovery(recovery("does_recover_signed")) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun recoveryByAnotherPersonsCodeInAWideWindow() = draw("settings-approval-recovery-signed-expanded") { Recovery(recovery("does_recover_signed")) }

    // denying it doesn't stop it, since the same code let this device in
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun recoveryByTheCodeOfThisDevice() = draw("settings-approval-recovery-same-code-compact") { Recovery(recovery("does_recover_same_code", mine = true)) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun recoveryByTheCodeOfThisDeviceInAWideWindow() = draw("settings-approval-recovery-same-code-expanded") { Recovery(recovery("does_recover_same_code", mine = true)) }

    // a Team that isn't paid for: a page that needs this device set up leads whoever may buy to the plan, and anybody else tries again
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun unpaidTeamForWhoeverMayBuy() = draw("team-unpaid-buy-compact") { UnpaidTeam(plan = {}) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun unpaidTeamForWhoeverMayBuyInAWideWindow() = draw("team-unpaid-buy-expanded") { UnpaidTeam(plan = {}) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun unpaidTeamForAnybodyElse() = draw("team-unpaid-retry-compact") { UnpaidTeam(plan = null) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun unpaidTeamForAnybodyElseInAWideWindow() = draw("team-unpaid-retry-expanded") { UnpaidTeam(plan = null) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun noApprovalsOffline() = draw("settings-approvals-empty-compact") {
        Approvals(ApprovalsUi(PageRead(KitShown(KitBody.Empty, KitStale.Offline, retry = true)), window(emptyList())))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun automaticApprovals() = draw("settings-auto-approvals-compact") { AutoApprovals(automatic) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theApprovalCheckDownloads() = draw("settings-auto-approvals-download-compact") {
        AutoApprovals(automatic.copy(check = SafetyCheckUi(Sdk.SidecarSafetyCheckGetting, byteCount = 300_000_000, doneByteCount = 90_000_000, canCancel = true)))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun noApprovalCheckOnThisPhone() = draw("settings-auto-approvals-none-compact") {
        AutoApprovals(automatic.copy(check = SafetyCheckUi(Sdk.SidecarSafetyCheckNone, Sdk.SidecarSafetyCheckReasonMemory)))
    }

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
    fun devicesThatWait() = draw("settings-devices-waiting-compact") { Devices(devices, waiting) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun whetherThePersonStillHasIt() = draw("settings-device-question-compact") {
        Devices(devices.copy(revocation = RevocationUi(1, "2", "Studio desktop", Sdk.SidecarRevokeStepReason)))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun sinceWhenADeviceIsGone() = draw("settings-device-reason-compact") {
        Devices(devices.copy(revocation = plan.copy(stepId = Sdk.SidecarRevokeStepReason, canPreview = true)))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun reportingARemovedDevice() = draw("settings-device-removed-compact") {
        Devices(devices.copy(revocation = RevocationUi(
            1, "3", "Old phone", Sdk.SidecarRevokeStepReason, removed = true, reasonId = Sdk.SidecarRevokeCompromise)))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aPlanThatWouldPauseThisDevice() = draw("settings-device-parks-self-compact") {
        Devices(devices.copy(revocation = RevocationUi(
            1, "2", "Studio desktop", Sdk.SidecarRevokeStepRefused, reasonId = Sdk.SidecarRevokeCompromise, heldAtMillis = AT,
            refusalId = Sdk.SidecarCodeRevokeParksSelf, anotherCanRevoke = true)))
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
    fun whatRemovedDevicesCouldStillSignInTo() = draw("settings-connections-replaces-compact") {
        Connections(connections.copy(replaces = replaces))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun replacingAnAccount() = draw("settings-connection-replace-compact") { Replacing(replaces.rows[0]) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun replacingACalendarsPassword() = draw("settings-calendar-replace-compact") { Replacing(replaces.rows[1]) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aRemovedDeviceCouldStillSignIn() = draw("settings-devices-replaces-compact") { Devices(devices.copy(replaces = replaces)) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun privacy() = draw("settings-privacy-compact") { Privacy(privacy) }

    /** Entries of the Team's record that hold a value somebody redacted, last on the page. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun flaggedForTheTeam() = draw("settings-privacy-flags-compact") { Privacy(flaggedPrivacy) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun nothingPrivateYet() = draw("settings-privacy-empty-compact") { Privacy(PrivacyUi()) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun privacyWide() = draw("settings-privacy-expanded") { Privacy(privacy) }

    /** T40 and T41 past twelve rows: a page for each list. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun longPrivacy() = draw("settings-privacy-long-compact") { Privacy(longPrivacy) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun redactedList() {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, TopLevelTabs.open) { Privacy(longPrivacy) } }
        compose.onNodeWithText("Redacted").performClick()
        compose.captureWindow("settings-privacy-redacted-compact")
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun noApprovalKeyYet() = draw("settings-privacy-key-none-compact") { OwnKey(key(Sdk.SidecarPresenceKeyNone)) }

    // the person's only device, and no recovery code: that comes first
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theRecoveryCodeBeforeAKey() = draw("settings-privacy-key-code-first-compact") {
        OwnKey(key(Sdk.SidecarPresenceKeyNone).copy(asksRecoveryCode = true))
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun theRecoveryCodeBeforeAPasskey() = draw("settings-privacy-key-code-first-large-rtl") {
        OwnKey(key(Sdk.SidecarPresenceKeyNone).copy(asksRecoveryCode = true), Passkeys(asked = true, possible = true, end = PasskeyEnd.Cancelled))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun approvalKeys() = draw("settings-privacy-key-compact") {
        OwnKey(key(Sdk.SidecarPresenceKeyOk, AT, others = listOf(OtherApprovalKey("a", "Example laptop", AT))))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun lostApprovalKey() = draw("settings-privacy-key-lost-compact") {
        OwnKey(key(Sdk.SidecarPresenceKeyLost, canChange = false, others = listOf(OtherApprovalKey("a", "Example laptop", AT))))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun noScreenLockForAKey() = draw("settings-privacy-key-no-lock-compact") { OwnKey(key(Sdk.SidecarPresenceKeyNoPasscode, canChange = false)) }

    // the app from Google Play: a passkey first, and the phone's lock beside it once that was left
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun aPasskeyFirst() = draw("settings-privacy-passkey-compact") { OwnKey(key(Sdk.SidecarPresenceKeyNone), Passkeys(asked = true, possible = true)) }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theLockAfterAPasskeyThatWasLeft() = draw("settings-privacy-passkey-left-compact") {
        OwnKey(key(Sdk.SidecarPresenceKeyNone), Passkeys(asked = true, possible = true, end = PasskeyEnd.Cancelled))
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun theLockWithoutAPasskey() = draw("settings-privacy-no-passkey-large-rtl") {
        OwnKey(key(Sdk.SidecarPresenceKeyNone), Passkeys(asked = true, possible = false))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun noKeyWithoutANetwork() = draw("settings-privacy-passkey-offline-compact") {
        OwnKey(key(Sdk.SidecarPresenceKeyNone), Passkeys(asked = true, possible = true, offline = true))
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun theLockIsUsedAfterItsQuestion() {
        val asked = mutableListOf<String>()
        val keys = object : ApprovalKeyActions {
            override fun add() {
                asked += "lock"
            }
        }
        val page = object : PrivacyActions {
            override fun addKey() {
                asked += "passkey"
            }
        }
        compose.setContent {
            URNetworkTheme {
                PrivacyFrame(
                    PrivacyUi(), token = Unit, actions = page, onBack = {}, approvalKey = key(Sdk.SidecarPresenceKeyNone),
                    passkeys = Passkeys(asked = true, possible = true, end = PasskeyEnd.Cancelled), keyActions = keys,
                )
            }
        }
        compose.onNodeWithText("No passkey was made.").assertExists()
        compose.onNodeWithText("Use this phone’s lock").performClick()
        compose.runOnIdle { assertEquals(emptyList<String>(), asked) }
        // the question says what turning the lock off does, before the yes
        compose.onNode(hasText("If you turn off your screen lock", substring = true) and hasAnyAncestor(isDialog())).assertExists()
        compose.onNode(hasText("Add") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        compose.runOnIdle { assertEquals(listOf("lock"), asked) }
    }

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
    private fun Recovery(detail: ApprovalDetail) {
        val row = ApprovalRow(detail.key, detail.kindId, "", "", detail.atMillis)
        Approvals(approvals.copy(rows = window(listOf(row) + approvals.rows.rows), detail = detail))
    }

    @Composable
    private fun UnpaidTeam(plan: (() -> Unit)?) = CompositionLocalProvider(LocalTeamPlan provides { plan }) {
        ApprovalsFrame(null, SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_TEAM_UNPAID, retry = {}), object : ApprovalsActions {}, onBack = {})
    }

    @Composable
    private fun AutoApprovals(ui: AutoApprovalsUi) =
        AutoApprovalsFrame(ui, SidecarHostState.Online, object : AutoApprovalsActions {}, onBack = {})

    @Composable
    private fun Disclosures(ui: DisclosuresUi) = DisclosuresFrame(ui, SidecarHostState.Online, object : DisclosuresActions {}, onBack = {})

    @Composable
    private fun Devices(ui: OtherDevicesUi, waiting: WaitingDevicesUi = WaitingDevicesUi()) =
        OtherDevicesFrame(ui, SidecarHostState.Online, object : OtherDevicesActions {}, onBack = {}, waiting = waiting)

    @Composable
    private fun Connections(ui: ConnectionsUi) = ConnectionsFrame(ui, SidecarHostState.Online, object : ConnectionsActions {}, onBack = {})

    @Composable
    private fun Replacing(replace: ConnectionReplace) =
        ReplacePane(connections.copy(replaces = replaces), replace, object : ConnectionsActions {}, onClose = {})

    @Composable
    private fun Privacy(ui: PrivacyUi) = PrivacyFrame(
        ui, token = ui, actions = object : PrivacyActions {}, onBack = {},
        approvalKey = key(Sdk.SidecarPresenceKeyNone), passkeys = Passkeys(asked = true, possible = true),
    )

    /** The page's part of the approval key, by default on a phone whose app makes no passkeys. */
    @Composable
    private fun OwnKey(key: ApprovalKeyUi, passkeys: Passkeys = Passkeys()) =
        PrivacyFrame(PrivacyUi(), token = key, actions = object : PrivacyActions {}, onBack = {}, approvalKey = key, passkeys = passkeys)

    private fun key(stateId: String, expiresAtMillis: Long = 0, canChange: Boolean = true, others: List<OtherApprovalKey> = emptyList()) =
        ApprovalKeyUi(PageRead(KitShown(KitBody.Content)), stateId, expiresAtMillis, canAdd = canChange, canRemove = canChange, others = others)

    private fun <R : KitRowValue> window(rows: List<R>) = KitWindow(rows, KitNewest.First)

    private val privacy = PrivacyUi(
        rewritePending = true, noteId = Sdk.SidecarPrivacyNoteCommits,
        entries = listOf(
            PrivacyEntry("1", 0, Sdk.SidecarPrivacySectionQuestions, kind = "Example API key", tail = "4f2a", place = "notes.txt", firstSeenMillis = AT,
                canKeep = true, canRedact = true, canRedactAll = true, recommended = true, noteId = Sdk.SidecarPrivacyNoteCommits,
                copies = listOf(PriorCopy(listOf("Example model service"), AT, rotate = true))),
            PrivacyEntry("2", 1, Sdk.SidecarPrivacySectionKept, tail = "91cc", place = "terminal", firstSeenMillis = AT, decidedBy = "Sam",
                decidedMillis = AT, kept = true, canRedact = true),
        ),
        saved = listOf(SavedSecret("3", 0, "Home router", "router.example", AT, lastUsedMillis = AT, canErase = true)),
    )

    private val flaggedPrivacy = privacy.copy(
        rewritePending = false, noteId = "", teamNoticeCount = 1, teamFlagCount = 9, teamFlagMoreCount = 7,
        teamFlags = listOf(
            TeamRecordFlag("7c1f09a2b4d84e11", listOf("subject", "detail"), canErase = true, logId = "l1"),
            TeamRecordFlag("a90210ce5f3b4c77", listOf("detail")),
        ),
    )

    private val longPrivacy = List(104) { index ->
        PrivacyEntry(
            "long-$index", index.toLong(),
            sectionId = when {
                index < 2 -> Sdk.SidecarPrivacySectionQuestions
                index % 4 == 0 -> Sdk.SidecarPrivacySectionKept
                else -> Sdk.SidecarPrivacySectionDecided
            },
            kind = "Example API key", tail = "%04x".format(index * 4099), place = "notes.txt", firstSeenMillis = AT,
            canKeep = index < 2, canRedact = index < 2 || index % 4 == 0, kept = 2 <= index && index % 4 == 0,
        )
    }.let { entries ->
        privacy.copy(
            split = true, entries = entries, savedCount = 1,
            questionCount = 2, decidedCount = entries.count { it.sectionId == Sdk.SidecarPrivacySectionDecided },
            keptCount = entries.count { it.sectionId == Sdk.SidecarPrivacySectionKept },
        )
    }

    // T87: the library with its date and size, a skill on its way out, and what the report said
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun skills() = draw("settings-skills-compact") { Skills(skills) }

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun skillsWide() = draw("settings-skills-expanded") { Skills(skills) }

    // as every device begins
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun noSkillLibraryYet() = draw("settings-skills-absent-compact") {
        Skills(SkillLibraryUi(read = content, stateId = Sdk.SidecarSkillLibraryDeleted, canSetOn = true, canBring = true, reportRead = content, canSetReportOn = true))
    }

    // it waits for Wi-Fi, a switch went back, and the person's own skills can't be read
    @Test
    @Config(qualifiers = RIGHT_TO_LEFT)
    fun skillLibraryThatWaitsRightToLeft() = draw("settings-skills-waiting-rtl") {
        Skills(
            SkillLibraryUi(
                read = content, stateId = Sdk.SidecarSkillLibraryWaiting, on = true, canSetOn = true, canUpdate = true, canDelete = true,
                ownProblem = "the repository is away", reportRead = content, canSetReportOn = true,
                errorActId = Sdk.SidecarSkillLibraryActSetReport, errorId = Sdk.SidecarStaleOffline,
            ),
        )
    }

    @Composable
    private fun Skills(ui: SkillLibraryUi) = SkillLibraryFrame(ui, SidecarHostState.Online, object : SkillLibraryActions {}, onBack = {})

    private val skills by lazy {
        SkillLibraryUi(
            read = content, stateId = Sdk.SidecarSkillLibraryHere, on = true, canSetOn = true, skillCount = 2233, madeAtMillis = AT, byteCount = 12_400_000,
            canDelete = true, own = listOf(OwnSkill("tax-forms", "tax-forms"), OwnSkill("trip-notes", "trip-notes", removing = true)),
            reportRead = content, reportOn = true, canSetReportOn = true,
            waiting = MissingCommands(commands = listOf("rsync" to 4, "watch" to 2), otherCount = 1),
            sent = listOf(MissingCommands(AT, listOf("tmux" to 3, "nmap" to 1))),
        )
    }

    // every row, as the sdk's settingsRows gives them. The picture has no Model providers: that row waits for the app's own list of them
    private val settingRows = listOf(
        Sdk.SidecarShellGroupApprovals to listOf(
            Sdk.SidecarShellRowPendingApprovals, Sdk.SidecarShellRowAutomaticApprovals, Sdk.SidecarShellRowLastingApprovals,
            Sdk.SidecarShellRowModelProviders,
        ),
        Sdk.SidecarShellGroupPrivacy to listOf(Sdk.SidecarShellRowPrivacy, Sdk.SidecarShellRowDisclosures, Sdk.SidecarShellRowNotices),
        Sdk.SidecarShellGroupDevices to listOf(
            Sdk.SidecarShellRowOtherDevices, Sdk.SidecarShellRowConnectedServices, Sdk.SidecarShellRowCalendars,
        ),
        Sdk.SidecarShellGroupAgents to listOf(
            Sdk.SidecarShellRowAgents, Sdk.SidecarShellRowModels, Sdk.SidecarShellRowMemory, Sdk.SidecarShellRowSkills, Sdk.SidecarShellRowDefaultMentor,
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

    // the sentences as the sdk puts them together: [standsId] says who can stop it. Approve only takes the card away
    private fun recovery(standsId: String, mine: Boolean = false) = ApprovalDetail(
        version = 1, key = "f", kindId = Sdk.SidecarApprovalKindRecoveryWindow, approvalId = "0190-ff", deviceId = "0190-f0", memberId = "0190-f1",
        claimedDeviceName = "Noor’s new phone", claimedMemberEmail = "noor@example.org", claimedMemberMine = mine, atMillis = AT,
        page = ApprovalPage(
            meanings = listOf(
                ApprovalNote("", id = if (mine) "does_recover_mine" else "does_recover_ask"),
                ApprovalNote("", id = standsId),
                ApprovalNote("", id = "does_recover_from", values = listOf(ApprovalValue("time", Sdk.SidecarApprovalValueTime, number = AT + 72 * 3_600_000L))),
            ),
        ),
        offersApprove = true, canApprove = true, canDeny = mine,
    )

    private val publish = ApprovalDetail(
        version = 1, key = "b", kindId = Sdk.SidecarApprovalKindRequest, actionId = "publish", approvalId = "0190-bb",
        deviceName = "Studio desktop", deviceId = "0190-cc", atMillis = AT, useCount = 1,
        text = "Publish notes.example at port 443",
        page = ApprovalPage(
            fields = listOf(
                ApprovalField(Sdk.SidecarApprovalFieldTarget, "notes.example"),
                ApprovalField(Sdk.SidecarApprovalFieldTainted, "true"),
            ),
        ),
        asksPresence = true, offersApprove = true, canApprove = true, canDeny = true,
    )

    // a mail that an agent wants to send, all of it in this app's words
    private val mail = ApprovalDetail(
        version = 1, key = "e", kindId = Sdk.SidecarApprovalKindRequest, actionId = "mail_send", approvalId = "0190-ee",
        deviceName = "Studio desktop", atMillis = AT, useCount = 1, text = "mail_send to sam@example.com",
        page = ApprovalPage(
            worded = true,
            meanings = listOf(ApprovalNote("", id = "does_send_mail")),
            fields = listOf(
                ApprovalField("from", "", values = listOf(ApprovalValue("from", Sdk.SidecarApprovalValueContent, "build@example.com"))),
                ApprovalField("to", "", values = listOf("sam@example.com", "noor@example.org").map { ApprovalValue("to", Sdk.SidecarApprovalValueContent, it) }),
                ApprovalField("agent_reason", "", values = listOf(ApprovalValue("agent_reason", Sdk.SidecarApprovalValueContent, "Sam asked for the build’s result by noon.\nIt is red since this morning.")), outside = true),
                ApprovalField("answer_by", "", values = listOf(ApprovalValue("answer_by", Sdk.SidecarApprovalValueTime, number = AT + 3_600_000))),
            ),
            warnings = listOf(ApprovalNote("", id = Sdk.SidecarApprovalNoteRequestReadOutside)),
            support = listOf(ApprovalField("content_hash", "", values = listOf(ApprovalValue("content_hash", Sdk.SidecarApprovalValueCode, "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08")))),
        ),
        offersApprove = true, canApprove = true, canDeny = true,
    )

    private val longMail = publish.copy(
        actionId = "tainted_send",
        text = "Send mail\nTo: billing@example.com\nSubject: Invoice 4417\n\n" + (1..40).joinToString("\n") { "Line $it of a long message" },
        page = publish.page.copy(warnings = listOf(ApprovalNote("The address isn’t one that this network has written to."))),
    )

    private val meetings = publish.copy(
        actionId = "calendar_write", text = "", useCount = 0, page = ApprovalPage(), onCount = 3,
        events = (1L..3L).map {
            ApprovalEvent(
                it, on = true, operationId = if (it == 2L) "change" else "add", title = "Planning $it",
                fields = listOf(
                    ApprovalField(Sdk.SidecarApprovalFieldStart, "2027-01-04 10:00", before = if (it == 2L) "2027-01-04 09:00" else "", changes = it == 2L),
                    ApprovalField(Sdk.SidecarApprovalFieldLocation, "Room $it"),
                ),
                warnings = if (it == 2L) listOf(ApprovalNote("The title holds characters that are shown escaped.")) else emptyList(),
            )
        },
    )

    private val automatic = AutoApprovalsUi(
        read = content, modeId = Sdk.SidecarAutoApprovalAuto, autoOffered = true, todayCount = 1, todayAskedCount = 1, canChange = true,
        check = SafetyCheckUi(Sdk.SidecarSafetyCheckReady, modelName = "Example check", publisherName = "Example Labs", licenseName = "MIT"),
        historyRead = content, historyComplete = false,
        history = window(
            listOf(
                AutoApproved("1", Sdk.SidecarAutoApprovalApproved, Sdk.SidecarAutoApprovalKindAddress, "example.com", "fetch_unlisted_url", AT, "Studio desktop", canMark = true),
                AutoApproved(
                    "2", Sdk.SidecarAutoApprovalAsked, Sdk.SidecarAutoApprovalKindCalendar, "Work", "calendar_write", AT, "Studio desktop",
                    reasons = listOf(ApprovalNote("", "check_people")),
                ),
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

    private val replaces = ReplacesUi(
        content,
        listOf(
            ConnectionReplace(
                "one", Sdk.SidecarReplaceConnection, "Work calendar", serviceId = "calendar", serviceName = "Example calendar",
                accountName = "sam@example.com", deviceNames = listOf("Old phone"), lostOrStolen = true, canReplace = true,
                keepsOld = true, pageUrl = "https://calendar.example/apps",
            ),
            ConnectionReplace(
                "home", Sdk.SidecarReplaceCalendar, "Home", formId = Sdk.SidecarCalendarFormCaldav, host = "caldav.example.com",
                reachId = Sdk.SidecarCalendarReachOther, held = true,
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
        thisLetIn = DeviceLetIn(Sdk.SidecarLetInKey, "mara@example.com", "Office phones", "Member", keyStands = true),
    )

    private val waiting = WaitingDevicesUi(
        rows = listOf(WaitingDevice("4", "Pixel 8", AT), WaitingDevice("5", "", AT, browser = true)),
        errorId = Sdk.SidecarWaitingDeviceUnproven, errorName = "Mara’s laptop",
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
