package com.bringyour.network.ui.burner.mailtools

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.count
import com.bringyour.network.ui.burner.forwarding.forwardingStateWord
import com.bringyour.network.ui.burner.senders.CleanupContacts
import com.bringyour.network.ui.burner.spam.SpamUi
import com.bringyour.network.ui.burner.spam.mailSpamController
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitListSearch
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
internal class MailToolsViewModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
    val contacts: CleanupContacts,
) : ViewModel() {
    val hostState = host.state
    val tools = sidecarPage(
        host, access, { sidecar, api -> sidecar.openMailToolsViewController(api) }, ::mailToolsController,
        isLoading = { it.read.isLoading },
    )

    /** What reads new mail for spam, for the row that leads there. */
    val spam = sidecarPage(host, access, { sidecar, api -> sidecar.openMailSpamViewController(api) }, ::mailSpamController, isLoading = { it.read.isLoading })
}

/** What the mail tools ask for. */
internal interface MailToolsActions {
    fun refresh() = Unit
    fun search(query: String) = Unit
    fun moreInboxes() = Unit
    fun show(inbox: ToolsInbox) = Unit
    fun countCleanup() = Unit

    /** Asks the person for the phone's contacts, whose senders Block Wizard then leaves out. */
    fun askContacts() = Unit
}

/** The tools of one inbox (B18), or the inboxes to choose one from with no [address]. */
@Composable
internal fun MailToolsScreen(
    address: String,
    groupRepoId: String,
    viewModel: MailToolsViewModel,
    onBack: () -> Unit,
    open: (BurnerRoute) -> Unit,
    // Settings, Automatic approvals, where calendar writes are asked for or not
    openApprovals: () -> Unit,
) {
    val page = viewModel.tools
    val host by viewModel.hostState.collectAsState()
    LaunchedEffect(page.holder, address, groupRepoId) {
        val controller = page.controller ?: return@LaunchedEffect
        // before the count, so no sender in the phone's contacts is in it
        if (address.isNotEmpty()) viewModel.contacts.handOver()
        controller.show(address, groupRepoId)
    }
    val scope = rememberCoroutineScope()
    var offersContacts by remember(viewModel) { mutableStateOf(!viewModel.contacts.allowed()) }
    val contactsRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // asked once while the page shows, whatever the answer
        offersContacts = false
        if (granted) {
            scope.launch {
                viewModel.contacts.handOver()
                page.controller?.countCleanup()
            }
        }
    }
    // a rule or forwarding was turned on or off on its page meanwhile
    LifecycleResumeEffect(page.holder) {
        page.controller?.countRules()
        page.controller?.readForwarding()
        onPauseOrDispose {}
    }
    val actions = remember(viewModel, open, contactsRequest) {
        object : MailToolsActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun search(query: String) {
                page.controller?.search(query)
            }

            override fun moreInboxes() {
                page.controller?.loadMore()
            }

            override fun show(inbox: ToolsInbox) = open(BurnerRoute.MailTools(inbox.address, inbox.groupRepoId))

            override fun countCleanup() {
                page.controller?.countCleanup()
            }

            override fun askContacts() = contactsRequest.launch(CleanupContacts.PERMISSION)
        }
    }
    MailToolsFrame(page.shown(), chosen = address.isNotEmpty(), host, actions, onBack, open, openApprovals, spam = viewModel.spam.shown(), offersContacts = offersContacts)
}

/** The mail tools, drawn from state alone. */
@Composable
internal fun MailToolsFrame(
    ui: MailToolsUi?,
    // one inbox's tools, and not the choice of one
    chosen: Boolean,
    host: SidecarHostState,
    actions: MailToolsActions,
    onBack: () -> Unit,
    open: (BurnerRoute) -> Unit = {},
    openApprovals: () -> Unit = {},
    spam: SpamUi? = null,
    // the phone's contacts are not read yet, and the person was not asked
    offersContacts: Boolean = false,
) {
    val title = stringResource(R.string.burner_mail_tools)
    val name = ui?.name.orEmpty().ifEmpty { ui?.address.orEmpty() }
    KitScreen(title = if (chosen && name.isNotEmpty()) pageAddress(name) else title, onBack = onBack) {
        if (chosen) Tools(ui, host, actions, open, openApprovals, spam, offersContacts) else Inboxes(ui, host, actions)
    }
}

@Composable
private fun Inboxes(ui: MailToolsUi?, host: SidecarHostState, actions: MailToolsActions) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read, host, empty = stringResource(R.string.burner_unavailable), failed = stringResource(R.string.load_failed),
    )
    KitColumn {
        read(read.shown, words, onRetry = actions::refresh) {
            if (ui?.canSearch == true) {
                block("search") {
                    KitListSearch(ui.query, stringResource(R.string.burner_search_title), actions::search)
                }
            }
            rows(ui?.inboxes.orEmpty(), key = { it.key }) { inbox ->
                KitRow(
                    title = inbox.name.ifEmpty { pageAddress(inbox.address) },
                    supporting = if (inbox.name.isEmpty()) null else pageAddress(inbox.address),
                    end = KitEnd.Go(),
                    onClick = { actions.show(inbox) },
                )
            }
            more(ui?.moreInboxes ?: KitMore.End, "", onMore = actions::moreInboxes)
        }
    }
}

@Composable
private fun Tools(
    ui: MailToolsUi?,
    host: SidecarHostState,
    actions: MailToolsActions,
    open: (BurnerRoute) -> Unit,
    openApprovals: () -> Unit,
    spam: SpamUi?,
    offersContacts: Boolean,
) {
    val calendarTitle = stringResource(R.string.calendar_links_title)
    val calendarRead = ui?.calendarRead ?: pageReadOf(host)
    val calendarWords = pageWords(
        calendarRead,
        host,
        empty = stringResource(R.string.calendar_links_empty),
        failed = stringResource(R.string.calendar_links_failed),
        notAllowed = stringResource(R.string.calendar_links_refused),
    )
    val checking = stringResource(R.string.burner_mail_tools_checking_access)
    val unavailable = stringResource(if (ui?.groupRepoId.isNullOrEmpty()) R.string.burner_unavailable else R.string.burner_group_unavailable)
    val hostRead = pageReadOf(host)
    KitColumn {
        when (ui?.target) {
            Sdk.SidecarMailToolsAvailable -> {
                if (ui.canClean) senders(ui, actions, open, offersContacts)
                if (spam != null && spam.read.shown.body == KitBody.Content) {
                    group("spam") {
                        KitRow(
                            title = stringResource(R.string.burner_spam_title),
                            supporting = if (spam.chosenName.isEmpty()) stringResource(R.string.burner_spam_model_filter) else pageName(spam.chosenName),
                            end = KitEnd.Go(),
                            onClick = { open(BurnerRoute.Spam) },
                        )
                    }
                }
                if (ui.canForward) {
                    group("forwarding") {
                        KitRow(
                            title = stringResource(R.string.burner_forwarding),
                            end = KitEnd.Go(forwardingStateWord(ui.forwardingId)?.let { stringResource(it) }),
                            onClick = { open(BurnerRoute.Forwarding) },
                        )
                    }
                }
                title(calendarTitle, key = "calendars-title")
                read(calendarRead.shown, calendarWords, onRetry = actions::refresh, key = "calendars", skeletonRows = 1, inCard = true) {
                    rows(ui.calendars, key = { "calendar:" + it.repoId }) { CalendarLine(it) }
                }
                group("events") {
                    val mode = when (ui.eventsModeId) {
                        Sdk.SidecarAutoApprovalAsk -> stringResource(R.string.settings_auto_approval_ask)
                        Sdk.SidecarAutoApprovalAuto -> stringResource(R.string.auto)
                        else -> null
                    }
                    KitRow(title = stringResource(R.string.burner_mail_tools_events), supporting = mode, end = KitEnd.Go(), onClick = openApprovals)
                }
            }
            Sdk.SidecarMailToolsUnavailable -> block("unavailable") {
                KitMessage(
                    unavailable,
                    action = KitAction(stringResource(R.string.retry), onClick = actions::refresh),
                )
            }
            else -> {
                if (ui != null || hostRead.shown.body == KitBody.Skeleton) {
                    note(checking, key = "checking")
                    block("skeleton") { KitSkeleton(3) }
                } else {
                    read(hostRead.shown, calendarWords, onRetry = actions::refresh, key = "host") {}
                }
            }
        }
    }
}

/** The Block Wizard, with how many senders it would show, and those already decided on. */
private fun KitColumnScope.senders(ui: MailToolsUi, actions: MailToolsActions, open: (BurnerRoute) -> Unit, offersContacts: Boolean) {
    group("senders") {
        val body = ui.cleanupRead.shown.body
        val label = stringResource(R.string.burner_cleanup_title)
        KitRow(
            title = if (body == KitBody.Content) stringResource(R.string.burner_cleanup_count, count(ui.cleanupCount)) else label,
            supporting = when (body) {
                KitBody.Empty -> stringResource(R.string.burner_cleanup_empty)
                KitBody.Content, KitBody.Skeleton -> null
                else -> stringResource(R.string.load_failed)
            },
            end = when (body) {
                KitBody.Skeleton -> KitEnd.Busy(label)
                KitBody.Content -> KitEnd.Go()
                KitBody.Empty -> KitEnd.None
                else -> KitEnd.Act(
                    KitAction(stringResource(R.string.retry), onClick = actions::countCleanup),
                )
            },
            onClick = if (body == KitBody.Content) ({ open(BurnerRoute.Cleanup()) }) else null,
        )
        if (offersContacts) {
            KitRow(
                title = stringResource(R.string.burner_cleanup_contacts),
                supporting = stringResource(R.string.burner_cleanup_contacts_line),
                onClick = actions::askContacts,
            )
        }
        KitRow(title = stringResource(R.string.burner_cleanup_history), end = KitEnd.Go(), onClick = { open(BurnerRoute.Blocked()) })
        if (ui.canRule) {
            KitRow(
                title = stringResource(R.string.burner_rules),
                supporting = if (ui.rulesOnCount == 0) null else pluralStringResource(R.plurals.burner_rules_on, ui.rulesOnCount, ui.rulesOnCount),
                end = KitEnd.Go(),
                onClick = { open(BurnerRoute.Rules) },
            )
        }
        KitRow(
            title = stringResource(R.string.burner_mail_tools_unsubscribe),
            supporting = stringResource(R.string.burner_cleanup_from_list),
        )
    }
}

@Composable
private fun CalendarLine(calendar: LinkedCalendar) {
    KitRow(
        title = calendar.label.ifEmpty { calendar.calendar },
        supporting = kitFacts(
            calendar.calendar.takeIf { it.isNotEmpty() && calendar.label.isNotEmpty() },
            if (calendar.host.isEmpty()) null else pageAddress(calendar.host),
            stringResource(if (calendar.writable) R.string.calendar_links_writable else R.string.calendar_links_read_only),
            if (calendar.isDefault) stringResource(R.string.calendar_links_default) else null,
        ),
    )
}
