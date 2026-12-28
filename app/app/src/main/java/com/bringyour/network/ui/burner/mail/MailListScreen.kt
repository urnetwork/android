package com.bringyour.network.ui.burner.mail

import android.content.Context
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.unreadText
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFilters
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitRowIcon
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.KitWindowState
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitWindowState
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMailListViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.inject.Inject

/** Which list a screen shows. */
internal sealed interface MailPlace {
    // B3: every inbox and group together, the categories left out (Q-UI-7)
    data object AllInboxes : MailPlace

    // B4 and B20, one inbox; a group's names its repository, so another that takes its address is not shown for it
    data class Inbox(val address: String, val groupRepoId: String = "") : MailPlace

    // B14, every address of a category by its label
    data class Category(val label: String) : MailPlace
}

@HiltViewModel
internal class MailListViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val mail = sidecarPage(
        host, access, { sidecar, api -> sidecar.openMailListViewController(api) }, ::mailListController,
        isLoading = { it.read.isLoading },
    )

    // Edit inbox reads nothing until its sheet shows it
    val edit = sidecarPage(host, access, { sidecar, api -> sidecar.openMailInboxEditViewController(api) }, ::inboxEditController)

    // held here, since a wide window moves the list between the NavHost and a pane of its own
    val scroll = KitWindowState(LazyListState())
}

/** What a list of mail asks for. */
internal interface MailListActions {
    fun refresh() = Unit
    fun showFolder(folder: String) = Unit
    fun narrow(address: String) = Unit
    fun loadOlder() = Unit
    fun loadNewer() = Unit
    fun lookFurther() = Unit
    fun atNewest(atNewest: Boolean) = Unit
    fun goToNewest() = Unit
    fun change(change: String, key: String) = Unit
    fun undo(number: Long) = Unit
    fun dismiss(number: Long) = Unit

    /** Whether the spam of the notice [number] may be reported to URnetwork. */
    fun answerReport(number: Long, report: Boolean) = Unit
}

private fun SidecarMailListViewController.show(place: MailPlace) {
    val zone = ZonedDateTime.now()
    setTimeZone(ZoneId.systemDefault().id, zone.offset.totalSeconds.toLong())
    when (place) {
        MailPlace.AllInboxes -> showAllInboxes()
        is MailPlace.Inbox -> if (place.groupRepoId.isEmpty()) showInbox(place.address) else showGroup(place.address, place.groupRepoId)
        is MailPlace.Category -> showCategory(place.label)
    }
}

/** The mail of [place]. A tap opens a message (B12). */
@Composable
internal fun MailListScreen(
    place: MailPlace,
    viewModel: MailListViewModel,
    // the message open beside the list, "" for none
    chosen: String,
    // null where the home is beside the list
    onBack: (() -> Unit)?,
    // the home, with its New message, stands beside the list
    besideHome: Boolean,
    open: (BurnerRoute) -> Unit,
    // the approval that a report of spam waits for
    openApproval: (approvalId: String) -> Unit,
) {
    val page = viewModel.mail
    val host by viewModel.hostState.collectAsState()
    LaunchedEffect(page.holder, place) { page.controller?.show(place) }
    val actions = remember(viewModel) {
        object : MailListActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun showFolder(folder: String) {
                viewModel.scroll.follow()
                page.controller?.showFolder(folder)
            }

            override fun narrow(address: String) {
                viewModel.scroll.follow()
                page.controller?.narrow(address)
            }

            override fun loadOlder() {
                page.controller?.loadOlder()
            }

            override fun loadNewer() {
                page.controller?.loadNewer()
            }

            override fun lookFurther() {
                page.controller?.lookFurther()
            }

            override fun atNewest(atNewest: Boolean) {
                page.controller?.setAtNewest(atNewest)
            }

            override fun goToNewest() {
                viewModel.scroll.follow()
                page.controller?.goToNewest()
            }

            override fun change(change: String, key: String) {
                page.controller?.change(change, key)
            }

            override fun undo(number: Long) {
                page.controller?.undo(number)
            }

            override fun dismiss(number: Long) {
                page.controller?.dismissNotice(number)
            }

            override fun answerReport(number: Long, report: Boolean) {
                page.controller?.answerSpamReport(number, report)
            }
        }
    }
    var editing by rememberSaveable(place) { mutableStateOf(false) }
    MailListFrame(
        page.shown(), place, host, actions, onBack, open, chosen, viewModel.scroll,
        besideHome = besideHome,
        onEditInbox = { editing = true },
        openApproval = openApproval,
    )
    if (editing && place is MailPlace.Inbox) {
        EditInboxSheet(place.address, viewModel.edit, host) { deleted ->
            editing = false
            if (deleted) onBack?.invoke()
        }
    }
}

/** A list of mail, drawn from state alone. */
@Composable
internal fun MailListFrame(
    ui: MailListUi?,
    place: MailPlace,
    host: SidecarHostState,
    actions: MailListActions,
    onBack: (() -> Unit)?,
    open: (BurnerRoute) -> Unit,
    chosen: String = "",
    scroll: KitWindowState = rememberKitWindowState(),
    besideHome: Boolean = false,
    onEditInbox: () -> Unit = {},
    openApproval: ((approvalId: String) -> Unit)? = null,
) {
    val read = ui?.read ?: pageReadOf(host)
    val group = read.errorId == Sdk.SidecarMailErrorGroup
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.burner_no_mail),
        failed = stringResource(R.string.load_failed),
        unavailable = when {
            group -> stringResource(R.string.burner_group_unavailable)
            read.errorId == Sdk.SidecarMailErrorNoMail -> stringResource(R.string.burner_not_ready)
            else -> null
        },
    )
    val title = when {
        place == MailPlace.AllInboxes -> stringResource(R.string.burner_all_inboxes)
        !ui?.name.isNullOrEmpty() -> pageAddress(ui.name)
        place is MailPlace.Inbox -> pageAddress(place.address)
        else -> stringResource(R.string.burner_folder_inbox)
    }
    val trash = stringResource(R.string.burner_folder_trash)
    val tools = stringResource(R.string.burner_mail_tools)
    val edit = stringResource(R.string.burner_edit_inbox)
    val facts = kitFacts(
        when (ui?.inboxKind) {
            Sdk.SidecarMailInboxMain -> stringResource(R.string.burner_inbox_main)
            Sdk.SidecarMailInboxAgent -> stringResource(R.string.burner_inbox_agent)
            else -> null
        },
        if (ui?.receives == false) stringResource(R.string.burner_not_receiving) else null,
        ui?.unread?.takeIf { 0 < it.count || it.more }?.let { stringResource(R.string.burner_unread_mark) + " " + unreadText(it) },
    )
    val unreadable = stringResource(R.string.burner_unreadable)
    val trashKept = ui?.trash?.let { kept -> mailTrashWords(kept)?.let { stringResource(it, kept.deviceName) } }
    val trashUnerased = ui?.trash?.unerasedCount?.takeIf { 0 < it }?.let { pluralStringResource(R.plurals.burner_trash_unerased, it, it) }
    val waits = stringResource(R.string.burner_mail_waits)
    val waitsNote = stringResource(R.string.burner_mail_waits_note)
    val waitsMore = stringResource(R.string.burner_mail_waits_more)
    val inbox = place as? MailPlace.Inbox
    KitScreen(
        title = title,
        onBack = onBack,
        // a message from a category's address waits for the core (AN-71), and one from
        // any address is the home's to begin where that is in sight
        action = if (
            ui == null || place is MailPlace.Category || read.shown.body == KitBody.Unavailable ||
            place == MailPlace.AllInboxes && besideHome
        ) {
            null
        } else {
            KitAction(stringResource(R.string.burner_new_message), Icons.Outlined.Edit) { open(BurnerRoute.Compose(from = inbox?.address.orEmpty())) }
        },
        overflow = if (ui == null || place == MailPlace.AllInboxes) {
            emptyList()
        } else {
            listOfNotNull(
                KitAction(tools) { open(BurnerRoute.MailTools(inbox?.address.orEmpty(), inbox?.groupRepoId.orEmpty())) }
                    .takeIf { ui.canManage && inbox != null },
                KitAction(edit, onClick = onEditInbox).takeIf { ui.canEditInbox && inbox != null },
                KitAction(trash) { actions.showFolder(Sdk.SidecarMailFolderTrash) },
            )
        },
        foot = when {
            ui?.notice != null -> ({ MailNoticeBar(ui.notice, actions::undo, actions::dismiss, actions::answerReport, openApproval) })
            // several pages held none of this list's mail: the person says whether to look on
            ui?.paused == true -> ({
                KitButton(KitAction(stringResource(R.string.burner_look_further), onClick = actions::lookFurther), KitWeight.Secondary, fill = true)
            })
            else -> null
        },
    ) {
        val head: KitColumnScope.() -> Unit = {
            block("search") { SearchRow(ui, place, open) }
            if (ui != null) picker(ui, place, actions)
            if (facts != null) note(facts, key = "facts")
            if (ui?.folder == Sdk.SidecarMailFolderSpam && ui.canManage && inbox != null) {
                group("senders") {
                    KitRow(
                        title = stringResource(R.string.burner_cleanup_spam),
                        end = KitEnd.Go(),
                        onClick = { open(BurnerRoute.Cleanup(spam = true)) },
                    )
                }
            }
            if (ui?.unreadable == true) note(unreadable, key = "unreadable")
            if (trashKept != null) note(trashKept, key = "trash")
            if (trashUnerased != null) note(trashUnerased, key = "trash_unerased")
            if (ui != null && (ui.waiting.isNotEmpty() || ui.waitingMore)) {
                title(waits, key = "waits")
                note(waitsNote, key = "waits_note")
                rows(ui.waiting, key = { "waits:" + it.key }) { MailWaitingRow(it) }
                if (ui.waitingMore) note(waitsMore, key = "waits_more")
            }
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {}
        }
        val window = ui?.window
        if (window == null || read.shown.body != KitBody.Content) {
            KitColumn(content = head)
        } else {
            MailWindow(ui, scroll, chosen, actions, open, head)
        }
    }
}

@Composable
private fun MailWindow(
    ui: MailListUi,
    scroll: KitWindowState,
    chosen: String,
    actions: MailListActions,
    open: (BurnerRoute) -> Unit,
    head: KitColumnScope.() -> Unit,
) {
    val days = rememberDays()
    KitWindowList(
        window = ui.window,
        failed = stringResource(R.string.burner_more_failed),
        onOlder = actions::loadOlder,
        onNewer = actions::loadNewer,
        state = scroll,
        onFollowing = actions::atNewest,
        groupTitle = days,
        head = head,
    ) { row ->
        MailRowItem(
            row = row,
            selected = row.key == chosen,
            onOpen = { open(BurnerRoute.Message(row.key)) },
            onNotSpam = if (row.canNotSpam) ({ actions.change(Sdk.SidecarMailChangeNotSpam, row.key) }) else null,
        )
    }
}

/** The way into search (B5), which has a page of its own. */
@Composable
private fun SearchRow(ui: MailListUi?, place: MailPlace, open: (BurnerRoute) -> Unit) {
    val name = ui?.name.orEmpty().ifEmpty { (place as? MailPlace.Inbox)?.address.orEmpty() }
    KitGroup {
        KitRow(
            title = if (place == MailPlace.AllInboxes || name.isEmpty()) {
                stringResource(R.string.burner_search_all)
            } else {
                stringResource(R.string.burner_search_one, pageAddress(name))
            },
            leading = { KitRowIcon(Icons.Outlined.Search) },
            onClick = {
                open(
                    when (place) {
                        MailPlace.AllInboxes -> BurnerRoute.Search()
                        is MailPlace.Inbox -> BurnerRoute.Search(address = place.address, groupRepoId = place.groupRepoId)
                        is MailPlace.Category -> BurnerRoute.Search(category = place.label)
                    },
                )
            },
        )
    }
}

/** The folders of one list, and the addresses that All inboxes or a category can be narrowed to. */
private fun KitColumnScope.picker(ui: MailListUi, place: MailPlace, actions: MailListActions) {
    if (place != MailPlace.AllInboxes) {
        block("folders") {
            // the trash stands with them while it shows
            val folders = mailFolders.filter { it != Sdk.SidecarMailFolderTrash || ui.folder == it }
            KitFilters(
                options = folders.map { KitOption(it, stringResource(mailFolderWord(it))) },
                selected = setOf(ui.folder),
                // the one that shows goes back to its newest mail
                onToggle = { folder -> if (folder == ui.folder) actions.goToNewest() else actions.showFolder(folder) },
            )
        }
    }
    if (ui.chips.isNotEmpty()) {
        block("inboxes") {
            val all = stringResource(R.string.burner_all)
            KitFilters(
                options = listOf(KitOption("", all)) + ui.chips.map { KitOption(it.address, pageAddress(it.name)) },
                selected = setOf(ui.chip),
                onToggle = { address -> actions.narrow(if (address == ui.chip) "" else address) },
            )
        }
    }
}

private val mailFolders = listOf(
    Sdk.SidecarMailFolderInbox,
    Sdk.SidecarMailFolderSent,
    Sdk.SidecarMailFolderSpam,
    Sdk.SidecarMailFolderArchive,
    Sdk.SidecarMailFolderTrash,
)

@StringRes
internal fun mailFolderWord(folder: String): Int = when (folder) {
    Sdk.SidecarMailFolderSent -> R.string.burner_folder_sent
    Sdk.SidecarMailFolderSpam -> R.string.burner_folder_spam
    Sdk.SidecarMailFolderArchive -> R.string.burner_folder_archive
    Sdk.SidecarMailFolderTrash -> R.string.burner_folder_trash
    else -> R.string.burner_folder_inbox
}

/** The words of a day a list groups its mail under. */
@Composable
internal fun rememberDays(): (String) -> String {
    val context = LocalContext.current
    val today = stringResource(R.string.burner_today)
    val yesterday = stringResource(R.string.burner_yesterday)
    val week = stringResource(R.string.burner_this_week)
    return remember(context, today, yesterday, week) {
        { day ->
            when (day) {
                Sdk.SidecarDayToday -> today
                Sdk.SidecarDayYesterday -> yesterday
                Sdk.SidecarDayWeek -> week
                else -> monthWords(context, day)
            }
        }
    }
}

// "2026-11" in the platform's own form of a month and its year
private fun monthWords(context: Context, month: String): String {
    val start = runCatching { YearMonth.parse(month) }.getOrNull() ?: return month
    val middle = start.atDay(15).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    return DateUtils.formatDateTime(
        context, middle, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_NO_MONTH_DAY,
    )
}
