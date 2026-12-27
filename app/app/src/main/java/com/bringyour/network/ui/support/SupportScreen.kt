package com.bringyour.network.ui.support

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitChip
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitFilters
import com.bringyour.network.ui.kit.KitMenuButton
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSpinner
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.KitWindowState
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitCardColor
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitWindowState
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.settings.disclosures.DisclosureUi
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarSupportViewController

/** What the Support tab asks for. */
@Stable
internal interface SupportActions {
    fun refresh() = Unit
    fun older() = Unit
    fun newer() = Unit
    fun atNewest(at: Boolean) = Unit
    fun visible(firstKey: String, lastKey: String) = Unit
    fun unread() = Unit
    fun filter(statusId: String) = Unit
    fun search(query: String) = Unit
    fun seen(key: String) = Unit
    fun type(value: TextFieldValue) = Unit
    fun send() = Unit
    fun sendAnyway() = Unit
    fun keepEditing() = Unit
    fun replyTo(entry: String) = Unit
    fun clearReply() = Unit
    fun delete(entry: String) = Unit
    fun resend(clientRef: String) = Unit
    fun discard(clientRef: String) = Unit
    fun eraseRecord(entry: String) = Unit
    fun closeErasure() = Unit
    fun openedNotice(text: DisclosureUi) = Unit
    fun acknowledge(text: DisclosureUi) = Unit
    fun closeNotice() = Unit
    fun openAttach() = Unit
    fun closeAttach() = Unit
    fun attach() = Unit
    fun pick(uris: List<String>) = Unit
    fun removeFile(key: String) = Unit
    fun checkFiles(checked: Boolean) = Unit
    fun checkBundle(checked: Boolean) = Unit
    fun removeBundle() = Unit
    fun readBundle() = Unit
    fun closeBundle() = Unit
    fun readDeviceLogs() = Unit

    /** One part of the text that is shown, from 0 to partCount - 1. */
    fun deviceLogsPart(index: Int): String = ""
    fun addDeviceLogs() = Unit
    fun closeDeviceLogs() = Unit
    fun removeDeviceLogs() = Unit
    fun setAgents(mayWrite: Boolean, mayAttach: Boolean) = Unit
    fun readAutomatic() = Unit
    fun setAutomatic(on: Boolean) = Unit
    fun rate() = Unit
}

/** Where the actions go: the controller open now, and the app's own picker and field. */
private class SupportCalls(private val viewModel: SupportViewModel, private val openRate: () -> Unit) : SupportActions {
    private inline fun call(act: SidecarSupportViewController.() -> Unit) {
        viewModel.support.controller?.act()
    }

    override fun refresh() = call { refresh() }
    override fun older() = call { loadOlder() }
    override fun newer() = call { loadNewer() }
    override fun atNewest(at: Boolean) = call { setAtNewest(at) }
    override fun visible(firstKey: String, lastKey: String) = call { setVisible(firstKey, lastKey) }
    override fun unread() = call { showUnread() }
    override fun filter(statusId: String) = call { setFilter(statusId) }
    override fun search(query: String) = call { search(query) }
    override fun seen(key: String) = call { markSeen(key) }
    override fun type(value: TextFieldValue) = viewModel.type(value)
    override fun send() = call { send() }
    override fun sendAnyway() = call { sendAnyway() }
    override fun keepEditing() = call { keepEditing() }
    override fun replyTo(entry: String) = call { replyTo(entry) }
    override fun clearReply() = call { clearReply() }
    override fun delete(entry: String) = call { delete(entry) }
    override fun resend(clientRef: String) = call { resend(clientRef) }
    override fun discard(clientRef: String) = call { discard(clientRef) }
    override fun eraseRecord(entry: String) = call { eraseRecord(entry) }
    override fun closeErasure() = call { closeErasure() }
    override fun openedNotice(text: DisclosureUi) = call { openedNotice(text.textVersion, text.textRevision, text.locale) }
    override fun acknowledge(text: DisclosureUi) = call { acknowledgeNotice(text.textVersion, text.textRevision, text.locale) }
    override fun closeNotice() = call { closeNotice() }
    override fun openAttach() = call { openAttach() }
    override fun closeAttach() = call { closeAttach() }
    override fun attach() = call { attach() }
    override fun pick(uris: List<String>) = viewModel.pick(uris)
    override fun removeFile(key: String) = call { removeFile(key) }
    override fun checkFiles(checked: Boolean) = call { setFilesChecked(checked) }
    override fun checkBundle(checked: Boolean) = call { setBundleChecked(checked) }
    override fun removeBundle() = call { removeBundle() }
    override fun readBundle() = call { readBundle() }
    override fun closeBundle() = call { closeBundle() }
    override fun readDeviceLogs() = call { readDeviceLogs() }
    override fun deviceLogsPart(index: Int) = viewModel.support.controller?.deviceLogsPart(index.toLong()).orEmpty()
    override fun addDeviceLogs() = call { addDeviceLogs() }
    override fun closeDeviceLogs() = call { closeDeviceLogs() }
    override fun removeDeviceLogs() = call { removeDeviceLogs() }
    override fun setAgents(mayWrite: Boolean, mayAttach: Boolean) = call { setAgents(mayWrite, mayAttach) }
    override fun readAutomatic() = viewModel.readAutomatic()
    override fun setAutomatic(on: Boolean) = viewModel.setAutomatic(on)
    override fun rate() = openRate()
}

/**
 * The Support tab (S1): the conversation with URnetwork's support, the newest
 * at the composer. The person's messages and their agents' stand at the end,
 * each agent's under its name with how it was sent; support's replies at the
 * start, as plain text with nothing in it to press. [asked] is what the page
 * that led here wants to say ([openSupport]): it goes into the field once.
 */
@Composable
internal fun SupportScreen(openRate: () -> Unit, viewModel: SupportViewModel = hiltViewModel(), asked: String = "", onAsked: () -> Unit = {}) {
    LifecycleStartEffect(viewModel) {
        viewModel.setShowing(true)
        onStopOrDispose { viewModel.setShowing(false) }
    }
    val host by viewModel.hostState.collectAsState()
    val help by viewModel.help.collectAsState()
    if (help.reasonId.isNotEmpty()) {
        val form = viewModel.form.shown()
        LaunchedEffect(viewModel.form.controller, form?.draftVersion) { if (form != null) viewModel.take(form) }
        AskOnce(asked, ready = form != null, onAsked) { viewModel.ask(asked, form = true) }
        SupportFormFrame(form, host, viewModel.field, viewModel::typeForm, viewModel::sendForm)
        return
    }
    val ui = viewModel.support.shown()
    val rate by rememberUpdatedState(openRate)
    val actions = remember(viewModel) { SupportCalls(viewModel) { rate() } }
    LaunchedEffect(viewModel.support.controller, ui?.draftVersion) { if (ui != null) viewModel.take(ui) }
    AskOnce(asked, ready = ui != null, onAsked) { viewModel.ask(asked, form = false) }
    LaunchedEffect(ui?.attached?.files, ui?.selection?.files, ui?.sending) { if (ui != null) viewModel.sweep(ui) }
    SupportFrame(ui, host, viewModel.field, actions, SupportPicking(viewModel.picking, viewModel.pickFailed, viewModel.settings), viewModel.automatic)
}

/** Runs [ask] once the draft that was kept is in the field, so after the effect that puts it there. */
@Composable
private fun AskOnce(asked: String, ready: Boolean, onAsked: () -> Unit, ask: () -> Unit) {
    LaunchedEffect(asked, ready) {
        if (asked.isEmpty() || !ready) return@LaunchedEffect
        ask()
        onAsked()
    }
}

/** What the app alone knows of the pictures being picked. */
internal class SupportPicking(
    val busy: Boolean = false,
    val failed: Boolean = false,
    val settings: SupportImageSettings = SupportImageSettings.default(),
)

/** Which of the tab's own sheets is open. */
private enum class SupportSheet { None, Notice, Agents }

/** The tab in its frame, drawn from state alone. */
@Composable
internal fun SupportFrame(
    ui: SupportUi?,
    host: SidecarHostState,
    field: TextFieldValue,
    actions: SupportActions,
    picking: SupportPicking = SupportPicking(),
    automatic: SupportAutomatic? = null,
) {
    val state = rememberKitWindowState()
    var sheet by rememberSaveable { mutableStateOf(SupportSheet.None) }
    // what waits for the person's yes: an item to delete, a message to discard
    var deleting by rememberSaveable { mutableStateOf("") }
    var discarding by rememberSaveable { mutableStateOf("") }
    val composerId = ui?.composerId.orEmpty()
    val agents = stringResource(R.string.support_agents)
    KitScreen(
        title = stringResource(R.string.support),
        onBack = null,
        overflow = if (ui?.agents?.known == true) listOf(KitAction(agents) { sheet = SupportSheet.Agents }) else emptyList(),
        foot = if (ui == null || composerId.isEmpty() || composerId == Sdk.SidecarSupportComposerHidden) null else {
            {
                SupportComposer(
                    ui, field, actions,
                    onNotice = { sheet = SupportSheet.Notice },
                )
            }
        },
    ) {
        SupportConversation(ui, host, state, actions, onDelete = { deleting = it }, onDiscard = { discarding = it })
    }

    if (ui == null) return
    SeeRows(ui.rows.rows, state, actions)
    // a version that was there when the page came was followed before, and a new controller counts from 0
    var arrived by rememberSaveable { mutableLongStateOf(ui.scrollVersion) }
    LaunchedEffect(ui.scrollVersion) {
        if (arrived != ui.scrollVersion && ui.scrollVersion != 0L) state.show(ui.scrollKey)
        arrived = ui.scrollVersion
    }
    when {
        ui.bundle != null -> SupportBundleSheet(ui.bundle, actions)
        ui.deviceLogs?.stateId == Sdk.SidecarSupportDeviceLogsShown -> SupportDeviceLogsSheet(ui.deviceLogs, actions)
        ui.attachOpen -> SupportAttachSheet(ui, picking, actions)
        ui.notice != null && (sheet == SupportSheet.Notice || ui.noticeWaits) ->
            SupportNoticeSheet(ui, ui.notice, actions) {
                sheet = SupportSheet.None
                actions.closeNotice()
            }
        sheet == SupportSheet.Agents -> SupportAgentsSheet(ui, actions, automatic) { sheet = SupportSheet.None }
        ui.erasure.stateId != Sdk.SidecarSupportErasureNone -> SupportErasureSheet(ui.erasure, actions)
    }
    when {
        ui.asksSecret -> SupportSecretConfirm(ui.secretFileName, actions)
        deleting.isNotEmpty() -> KitConfirm(
            title = stringResource(R.string.support_delete_title, deleting),
            body = stringResource(R.string.support_delete_text),
            confirm = KitAction(stringResource(R.string.delete), danger = true) {
                actions.delete(deleting)
                deleting = ""
            },
            onDismiss = { deleting = "" },
        )
        discarding.isNotEmpty() -> KitConfirm(
            title = stringResource(R.string.burner_discard_title),
            body = stringResource(R.string.support_discard_text),
            confirm = KitAction(stringResource(R.string.burner_discard), danger = true) {
                actions.discard(discarding)
                discarding = ""
            },
            onDismiss = { discarding = "" },
        )
    }
}

/**
 * Tells the first and the last row in view, and which unread replies are among
 * them, by where the list stands: it also makes rows ready that nobody sees yet.
 */
@Composable
private fun SeeRows(rows: List<SupportRow>, state: KitWindowState, actions: SupportActions) {
    val seen by remember(rows, state) {
        val unread = rows.associate { it.key to it.unread }
        derivedStateOf {
            val visible = state.list.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }.filter(unread::containsKey)
            SeenRows(visible.firstOrNull().orEmpty(), visible.lastOrNull().orEmpty(), visible.filter { unread[it] == true })
        }
    }
    LaunchedEffect(seen.firstKey, seen.lastKey) { actions.visible(seen.firstKey, seen.lastKey) }
    LaunchedEffect(seen.unread) { seen.unread.forEach(actions::seen) }
}

private data class SeenRows(val firstKey: String, val lastKey: String, val unread: List<String>)

@Composable
private fun SupportConversation(
    ui: SupportUi?,
    host: SidecarHostState,
    state: KitWindowState,
    actions: SupportActions,
    onDelete: (String) -> Unit,
    onDiscard: (String) -> Unit,
) {
    val read = ui?.read ?: pageReadOf(host)
    if (read.shown.body == KitBody.Unavailable && ui != null) {
        SupportNotOpen(read, actions)
        return
    }
    val filtered = ui != null && (ui.showsFilters || ui.filterStatusId.isNotEmpty())
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(if (filtered) R.string.support_no_matches else R.string.support_empty_line),
        failed = stringResource(R.string.load_failed),
    )
    val searchLabel = stringResource(R.string.support_search)
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    if (ui == null || read.shown.body == KitBody.Skeleton) {
        KitColumn { read(read.shown, words, onRetry = actions::refresh) {} }
        return
    }
    val context = LocalContext.current
    KitWindowList(
        window = ui.rows,
        failed = words.failed,
        onOlder = actions::older,
        onNewer = actions::newer,
        state = state,
        onFollowing = actions::atNewest,
        onCard = false,
        groupTitle = { day -> day.toLongOrNull()?.let { supportDayText(context, it) } ?: day },
        head = {
            if (ui.showsFilters) {
                block("search") {
                    KitSearch(
                        value = query,
                        onChange = {
                            if (it.text != query.text) actions.search(it.text)
                            query = it
                        },
                        label = searchLabel,
                    )
                }
                block("filters") { SupportFilters(ui, actions) }
            }
            read(read.shown, words, onRetry = actions::refresh) {}
        },
    ) { row -> SupportRowItem(row, ui, actions, onDelete, onDiscard) }
}

/** The states items stand at, each with how many. */
@Composable
private fun SupportFilters(ui: SupportUi, actions: SupportActions) {
    val options = ui.statusCounts.map { KitOption(it.statusId, "${supportStatus(it.statusId).orEmpty()} ${kitCount(it.count)}") }
    KitFilters(options, setOf(ui.filterStatusId), onToggle = { actions.filter(if (it == ui.filterStatusId) "" else it) })
}

/** Support isn't there to write to: why, and the survey while it isn't open yet. */
@Composable
private fun SupportNotOpen(read: PageRead, actions: SupportActions) {
    val closed = supportClosed(read.errorId)
    KitColumn {
        block("closed") {
            KitMessage(
                stringResource(closed ?: R.string.support_not_open),
                action = if (closed == null) KitAction(stringResource(R.string.settings_rate_urnetwork), onClick = actions::rate) else null,
            )
        }
    }
}

private val MyBubble: Color @Composable get() = Pink.copy(alpha = 0.12f).compositeOver(kitCardColor())
private val AgentBubble: Color @Composable get() = BlueMedium.copy(alpha = 0.10f).compositeOver(kitCardColor())

@Composable
private fun SupportRowItem(
    row: SupportRow,
    ui: SupportUi,
    actions: SupportActions,
    onDelete: (String) -> Unit,
    onDiscard: (String) -> Unit,
) {
    val fromSupport = row.senderId == Sdk.SidecarSupportSenderSupport
    val resources = LocalResources.current
    val context = LocalContext.current
    val sent = remember(row, resources) {
        val files = row.files.map { kitFacts(it.name, Formatter.formatShortFileSize(context, it.byteCount)).orEmpty() }
        val bundle = row.bundleEventCount?.let {
            kitFacts(
                resources.getString(R.string.support_attach_bundle),
                resources.getQuantityString(R.plurals.support_bundle_events, it.toInt(), it.toInt()),
            )
        }
        files + listOfNotNull(bundle)
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = KitSpace.xs),
        horizontalAlignment = if (fromSupport) Alignment.Start else Alignment.End,
        verticalArrangement = Arrangement.spacedBy(KitSpace.xs),
    ) {
        if (row.text.isNotEmpty() || sent.isNotEmpty()) {
            // who wrote it and what they wrote are read as one
            Column(
                Modifier.semantics(mergeDescendants = true) {},
                horizontalAlignment = if (fromSupport) Alignment.Start else Alignment.End,
                verticalArrangement = Arrangement.spacedBy(KitSpace.xs),
            ) {
                val sender = if (row.showsSender) supportSender(row.senderId) else null
                if (sender != null) {
                    Text(
                        kitFacts(row.agentName.ifEmpty { null }, stringResource(sender)).orEmpty(),
                        style = KitType.caption,
                        color = TextMuted,
                    )
                }
                SupportBubble(
                    row.text, sent,
                    when (row.senderId) {
                        Sdk.SidecarSupportSenderSupport -> kitCardColor()
                        Sdk.SidecarSupportSenderYou -> MyBubble
                        else -> AgentBubble
                    },
                    fromSupport,
                )
            }
        }
        if (row.endsItem || row.outboxId.isNotEmpty()) SupportRowFoot(row, ui, actions, onDelete, onDiscard)
    }
}

/** One message as plain text: it can be selected and copied, and nothing in it is made a link or a button. */
@Composable
private fun SupportBubble(text: String, sent: List<String>, color: Color, fromSupport: Boolean) {
    Column(
        Modifier
            .padding(start = if (fromSupport) KitSpace.none else KitSpace.xxl, end = if (fromSupport) KitSpace.xxl else KitSpace.none)
            .widthIn(max = 480.dp)
            .clip(KitShape.group)
            .background(color)
            .padding(horizontal = KitSpace.m, vertical = KitSpace.s),
    ) {
        if (text.isNotEmpty()) SelectionContainer { Text(text, style = KitType.body.copy(textDirection = TextDirection.Content), color = TextPrimary) }
        sent.forEach { Text(it, style = KitType.detail, color = TextMuted) }
    }
}

/** Under an item's last message its number and status, and under one still here where it stands, with what can be done. */
@Composable
private fun SupportRowFoot(
    row: SupportRow,
    ui: SupportUi,
    actions: SupportActions,
    onDelete: (String) -> Unit,
    onDiscard: (String) -> Unit,
) {
    val writes = ui.composerId == Sdk.SidecarSupportComposerOpen || ui.composerId == Sdk.SidecarSupportComposerAsksFirst
    val busy = (row.clientRef.isNotEmpty() && row.clientRef in ui.busyIds) || (row.entry.isNotEmpty() && row.entry in ui.busyIds)
    val again = stringResource(R.string.burner_send_again)
    val discard = stringResource(R.string.burner_discard)
    val reply = stringResource(R.string.support_reply_on, row.entry)
    val delete = stringResource(R.string.delete)
    val menu = buildList {
        if (row.canResend) add(KitAction(again) { actions.resend(row.clientRef) })
        if (row.canReply && writes) add(KitAction(reply) { actions.replyTo(row.entry) })
        if (row.canDiscard) add(KitAction(discard, danger = true) { onDiscard(row.clientRef) })
        if (row.canDelete) add(KitAction(delete, danger = true) { onDelete(row.entry) })
    }
    Row(
        Modifier.heightIn(min = KitSpace.icon),
        horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (row.entry.isNotEmpty()) Text(supportNumber(row.entry), style = KitType.caption, color = TextMuted)
        when (row.outboxId) {
            "" -> supportStatus(row.statusId, row.fixedVersion)?.let { KitChip(it, supportStatusTone(row.statusId)) }
            Sdk.SidecarSupportOutboxNotSent -> KitChip(stringResource(R.string.support_status_not_sent), KitTone.Danger)
            Sdk.SidecarSupportOutboxApproval -> KitChip(stringResource(R.string.waiting_for_approval), KitTone.Caution)
            else -> KitChip(stringResource(R.string.support_status_sending))
        }
        when {
            busy -> KitSpinner(stringResource(R.string.support_status_sending))
            menu.isNotEmpty() -> KitMenuButton(menu, stringResource(R.string.support_item_actions, row.entry))
        }
    }
}
