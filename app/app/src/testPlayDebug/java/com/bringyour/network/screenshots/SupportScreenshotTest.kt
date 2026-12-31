package com.bringyour.network.screenshots

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.account.storage.StorageMoveSamples
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitStale
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.settings.disclosures.DisclosureUi
import com.bringyour.network.ui.shell.ShellBar
import com.bringyour.network.ui.shell.ShellBarLine
import com.bringyour.network.ui.shell.ShellUpdateLine
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.network.ui.support.SupportActions
import com.bringyour.network.ui.support.SupportAgents
import com.bringyour.network.ui.support.SupportAttachContent
import com.bringyour.network.ui.support.SupportAttachments
import com.bringyour.network.ui.support.SupportBundle
import com.bringyour.network.ui.support.SupportDeviceLogs
import com.bringyour.network.ui.support.SupportDeviceLogsContent
import com.bringyour.network.ui.support.SupportDeviceLogsFoot
import com.bringyour.network.ui.support.SupportErasure
import com.bringyour.network.ui.support.SupportFile
import com.bringyour.network.ui.support.SupportFormFrame
import com.bringyour.network.ui.support.SupportFormUi
import com.bringyour.network.ui.support.SupportFrame
import com.bringyour.network.ui.support.SupportPicking
import com.bringyour.network.ui.support.SupportRow
import com.bringyour.network.ui.support.SupportStatusCount
import com.bringyour.network.ui.support.SupportUi
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * The Support tab (S1 to S3 in DESIGN-UI.md), drawn from fixed states. What
 * the states mean is the sdk controller's tests' to cover.
 */
class SupportScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun conversation() = draw("support-compact", conversation)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun conversationExpanded() = draw("support-expanded", conversation)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT)
    fun conversationRightToLeft() = draw("support-rtl", conversation)

    /** The oldest unread reply stands above what is shown: the link says how many there are and points up. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun unreadReplyAbove() = draw("support-unread-compact", conversation.copy(unreadCount = 2, unreadWay = Sdk.SidecarSupportUnreadUp))

    /** The shell's own parts (ST1): the migration bar over a tab, and the five tabs. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun migrationBar() = drawBar("shell-compact")

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun migrationBarExpanded() = drawBar("shell-expanded")

    /** The last days before the files of a plan that ended are deleted. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun planEndBar() = drawBar("shell-plan-end-compact", bar = bar.copy(kindId = "plan_end", actionId = "open", screenId = "storage", lines = StorageMoveSamples.barLines))

    /** Over it, and over every tab, that the network needs a newer version (decision 1264). */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun updateRequired() = drawBar("shell-update-compact", updateRequired = true)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT, fontScale = 1.5f)
    fun updateRequiredLargeTextRtl() = drawBar("shell-update-large-rtl", updateRequired = true)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun firstMessage() = draw("support-first-compact", SupportUi(
        PageRead(KitShown(KitBody.Empty)), window(emptyList()),
        composerId = Sdk.SidecarSupportComposerAsksFirst, notice = notice.copy(acknowledged = false),
    ))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun notOpenYet() = draw("support-not-open-compact", SupportUi(
        PageRead(KitShown(KitBody.Unavailable)), window(emptyList()), composerId = Sdk.SidecarSupportComposerHidden,
    ))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun offlineWithARefusalAndAReply() = draw(
        "support-offline-compact",
        conversation.copy(
            read = PageRead(KitShown(KitBody.Content, KitStale.Offline), 0),
            bannerId = Sdk.SidecarSupportBannerOffline,
            refusalId = Sdk.SidecarSupportRefusedTooLong,
            replyEntry = "100171",
            attached = SupportAttachments(listOf(screenshot), filesChecked = true, bundleChecked = true, checkedCount = 2),
        ),
        "It still stops after about ten minutes.",
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun longConversation() = draw("support-long-compact", conversation.copy(
        showsFilters = true,
        rows = window(conversation.rows.rows.mapIndexed { index, row -> row.copy(group = if (index < 3) "20088" else "20089") }),
        statusCounts = listOf(
            SupportStatusCount(Sdk.SidecarSupportStatusInProgress, 2), SupportStatusCount(Sdk.SidecarSupportStatusFixed, 14),
            SupportStatusCount(Sdk.SidecarSupportStatusClosed, 6),
        ),
        filterStatusId = Sdk.SidecarSupportStatusFixed,
    ))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun noticeToAcknowledge() = draw(
        "support-notice-compact", conversation.copy(notice = notice.copy(acknowledged = false), noticeWaits = true),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun attach() = draw("support-attach-compact", conversation.copy(
        attachOpen = true, fileMaxCount = 3, deviceLogs = SupportDeviceLogs(Sdk.SidecarSupportDeviceLogsOff, canAdd = true),
    ))

    /** The logs of this phone, added: their size, a way to see them again, and the switch that takes them away. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun deviceLogsAdded() = drawAttach("support-device-logs-added-compact", added)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun deviceLogsFailedLargeText() = drawAttach(
        "support-device-logs-failed-large", conversation.copy(deviceLogs = SupportDeviceLogs(Sdk.SidecarSupportDeviceLogsFailed, canAdd = true)),
    )

    /** The whole text before anything is added. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun deviceLogs() = drawLogs("support-device-logs-compact", shownLogs)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun deviceLogsExpanded() = drawLogs("support-device-logs-expanded", shownLogs)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT)
    fun deviceLogsLowWindow() = drawLogs("support-device-logs-low", shownLogs)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT)
    fun deviceLogsRightToLeft() = drawLogs("support-device-logs-rtl", shownLogs)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun deviceLogsWithoutRoomLargeText() = drawLogs("support-device-logs-full-large", shownLogs.copy(canAdd = false))

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun bundle() = draw("support-bundle-expanded", conversation.copy(bundle = SupportBundle(
        PageRead(KitShown(KitBody.Content)), 412, 8, List(60) { "2026-11-12T09:41:%02dZ connect attempt %d".format(it, it) },
    )))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun eraseRecord() = draw("support-erase-compact", conversation.copy(
        erasure = SupportErasure(Sdk.SidecarSupportErasureOffered, "100171", teamKeepsRow = true),
    ))

    /** Support while this phone's Sidecar can't start: why, and a field that needs none. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun formWhileTheServerDoesNotAnswer() = drawForm("support-form-compact", form, "no_answer", "Setting up never ends on this phone.")

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun formExpanded() = drawForm("support-form-expanded", form, "no_answer", "Setting up never ends on this phone.")

    @Test
    @Config(qualifiers = "ar-ldrtl-" + WindowSizes.COMPACT)
    fun formRightToLeft() = drawForm("support-form-rtl", form, "no_answer", "Setting up never ends on this phone.")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun formWithoutANetwork() = drawForm(
        "support-form-offline-compact", form.copy(offline = true, canSend = false, attached = "start: no_connection, app: 2026.12.3"),
        "no_connection", "Setting up never ends on this phone.",
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun formSent() = drawForm("support-form-sent-compact", form.copy(stateId = Sdk.SidecarSupportFormSent, canSend = false), "no_answer", "")

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun formNotConfirmed() = drawForm(
        "support-form-unknown-compact", form.copy(errorId = Sdk.SidecarSupportFormErrorUnknown), "no_answer", "Setting up never ends on this phone.",
    )

    private val form = SupportFormUi(canSend = true, attached = "start: no_answer, app: 2026.12.3")

    private fun drawForm(name: String, ui: SupportFormUi, code: String, text: String) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.SUPPORT_CONVERSATION, TopLevelTabs.open) {
                SupportFormFrame(ui, SidecarHostState.Unavailable(code, retry = {}), TextFieldValue(text), {}, {})
            }
        }
        compose.captureWindow(name)
    }

    private fun draw(name: String, ui: SupportUi, text: String = "") {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.SUPPORT_CONVERSATION, TopLevelTabs.open) { Support(ui, text) }
        }
        compose.captureWindow(name)
    }

    private val shownLogs = SupportDeviceLogs(Sdk.SidecarSupportDeviceLogsShown, partCount = 12, byteCount = 9_600, canAdd = true)

    private val logActions = object : SupportActions {
        override fun deviceLogsPart(index: Int) =
            (0 until 10).joinToString("") { "I 2026-12-27T09:%02d:%02dZ transport: attempt %d ended after 1.2s\n".format(index, it, index * 10 + it) }
    }

    private fun drawAttach(name: String, ui: SupportUi) = drawSheet(name) {
        KitSheetContent(stringResource(R.string.support_attach_title)) { SupportAttachContent(ui, SupportPicking(), logActions, onChoose = {}) }
    }

    private fun drawLogs(name: String, logs: SupportDeviceLogs) = drawSheet(name) {
        val reading = rememberKitAsked(name)
        KitSheetContent(stringResource(R.string.support_device_logs_title), { SupportDeviceLogsFoot(logs, reading.read, logActions) }, reading) {
            SupportDeviceLogsContent(logs, logActions)
        }
    }

    private fun drawSheet(name: String, sheet: @Composable ColumnScope.() -> Unit) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.SUPPORT_CONVERSATION, TopLevelTabs.open) {
                SheetOver(page = { Support(conversation, "") }, sheet = sheet)
            }
        }
        compose.captureWindow(name)
    }

    private fun drawBar(name: String, updateRequired: Boolean = false, bar: ShellBar = this.bar) {
        compose.setContent {
            AppWindow(viewModels, TopLevelScaffoldRoutes.SUPPORT_CONVERSATION, TopLevelTabs.open) {
                Column {
                    ShellUpdateLine(updateRequired) {}
                    ShellBarLine(bar) {}
                    Support(conversation, "")
                }
            }
        }
        compose.captureWindow(name)
    }

    private val bar = ShellBar(
        kindId = "waiting", repoCount = 3, byteCount = 1_200_000_000, movedByteCount = 0, holderName = "sam-phone",
        destinationName = "nas", skippedRepoNames = emptyList(), daysLeft = 0, actionId = "move", screenId = "storage_move",
    )

    @Composable
    private fun Support(ui: SupportUi, text: String) =
        SupportFrame(ui, SidecarHostState.Online, TextFieldValue(text), object : SupportActions {})

    private fun window(rows: List<SupportRow>) = KitWindow(rows, KitNewest.Last)

    private val screenshot = SupportFile("1", "screenshot-3f2a91c0.png", byteCount = 340_000)

    private val notice = DisclosureUi(
        version = 1, id = "support", textVersion = 3, textRevision = 1, locale = "en", labelText = "",
        // the core's own words (support:urnetwork)
        summary = "Not end-to-end encrypted: URnetwork's support team and the AI models on its own machines read everything " +
            "you and your agents send to support, and nothing else of yours. No other company reads it for us.",
        exposed = listOf("Each message, each file and log sent with it, and each reply is kept readable on URnetwork's support service"),
        privateLines = listOf("Your mail, passwords and storage"),
        asksText = "", acknowledged = true,
    )

    private val conversation = SupportUi(
        read = PageRead(KitShown(KitBody.Content)),
        rows = window(
            listOf(
                SupportRow(
                    "a", kindId = Sdk.SidecarSupportRowMessage, senderId = Sdk.SidecarSupportSenderYou, entry = "100171",
                    text = "The connection stops after ten minutes on my laptop.", files = listOf(screenshot), bundleEventCount = 412,
                ),
                SupportRow(
                    "b", kindId = Sdk.SidecarSupportRowMessage, senderId = Sdk.SidecarSupportSenderSupport, entry = "100171",
                    showsSender = true, text = "Thanks. We found the cause and a fix is on its way.", endsItem = true,
                    statusId = Sdk.SidecarSupportStatusInProgress, canReply = true, canDelete = true,
                ),
                SupportRow(
                    "c", kindId = Sdk.SidecarSupportRowMessage, senderId = Sdk.SidecarSupportSenderAgentApproved, entry = "100180",
                    agentName = "docs-sync", showsSender = true, text = "The build tool can’t find the sdk’s arm64 file.",
                    endsItem = true, statusId = Sdk.SidecarSupportStatusFixedIn, fixedVersion = "2026.11.30", canReply = true,
                    canDelete = true,
                ),
                SupportRow(
                    "d", kindId = Sdk.SidecarSupportRowOutbox, senderId = Sdk.SidecarSupportSenderYou, clientRef = "01",
                    text = "Is there a way to pause it at night?", outboxId = Sdk.SidecarSupportOutboxNotSent,
                    canResend = true, canDiscard = true,
                ),
            ),
        ),
        composerId = Sdk.SidecarSupportComposerOpen,
        notice = notice,
        agents = SupportAgents(known = true, mayWrite = true),
        fileMaxCount = 3,
    )

    private val added = conversation.copy(
        selection = SupportAttachments(
            listOf(SupportFile("2", "device-logs.txt", byteCount = 9_600, deviceLogs = true)), filesChecked = true, checkedCount = 1,
        ),
        deviceLogs = SupportDeviceLogs(Sdk.SidecarSupportDeviceLogsAdded, byteCount = 9_600, canAdd = true),
    )
}
