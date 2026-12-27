package com.bringyour.network.ui.burner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.TextFieldValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.balance.FirstSuggestion
import com.bringyour.network.ui.burner.compose.OutboxUi
import com.bringyour.network.ui.burner.compose.outboxState
import com.bringyour.network.ui.burner.deletions.RemovedDeletionsUi
import com.bringyour.network.ui.burner.deletions.removedDeletionsRow
import com.bringyour.network.ui.burner.indexer.IndexerNoticeCard
import com.bringyour.network.ui.burner.records.RecordsNeed
import com.bringyour.network.ui.burner.records.mailStartsText
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitListSearch
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitRowIcon
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTier
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitTier
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.text
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import java.text.NumberFormat
import kotlinx.coroutines.launch

/** What Burner's home asks for. */
internal interface BurnerHomeActions {
    val address: AddressActions get() = object : AddressActions {}
    val inbox: AddressActions get() = object : AddressActions {}

    fun refresh() = Unit
    fun openNewInbox() = Unit
    fun closeNewInbox() = Unit
    fun setInboxSettings(displayName: String, inAllInboxes: Boolean) = Unit
    fun saveInboxSettings() = Unit
    fun setSendWhenApproved(on: Boolean) = Unit
    fun search(query: String) = Unit
    fun moreCategories() = Unit
    fun setBurnedOpen(open: Boolean) = Unit
    fun moreBurned() = Unit
    fun moreLogins() = Unit
    fun turnOnMailRules() = Unit
    fun gotIndexerNotice(key: String) = Unit
}

/**
 * The Burner tab's first page (B1, B2, B9): the person's inboxes, groups and
 * categories with their unread counts and live codes, and what they start
 * with before they have an address. While mail is off it is the way to the
 * person's saved logins.
 */
@Composable
internal fun BurnerHomeScreen(
    open: (BurnerRoute) -> Unit,
    viewModel: BurnerHomeViewModel = hiltViewModel(),
    // what is open beside the home in a wide window, null for nothing
    chosen: BurnerRoute? = null,
    onPair: () -> Unit = {},
) {
    val page = viewModel.home
    val host by viewModel.hostState.collectAsState()
    val ui = page.shown()
    val actions = remember(viewModel) {
        object : BurnerHomeActions {
            override val address = object : AddressActions {
                override fun edit(text: String) {
                    page.controller?.editName(text)
                }

                override fun checkAgain() {
                    page.controller?.checkNameAgain()
                }

                override fun create() {
                    page.controller?.createAddress()
                }
            }

            override val inbox = object : AddressActions {
                override fun edit(text: String) {
                    page.controller?.editNewInbox(text)
                }

                override fun checkAgain() {
                    page.controller?.checkNewInboxAgain()
                }

                override fun create() {
                    page.controller?.createInbox()
                }
            }

            override fun refresh() {
                page.controller?.refresh()
            }

            override fun openNewInbox() {
                page.controller?.openNewInbox()
            }

            override fun closeNewInbox() {
                page.controller?.closeNewInbox()
            }

            override fun setInboxSettings(displayName: String, inAllInboxes: Boolean) {
                page.controller?.setNewInboxSettings(displayName, inAllInboxes)
            }

            override fun saveInboxSettings() {
                page.controller?.saveNewInboxSettings()
            }

            override fun setSendWhenApproved(on: Boolean) {
                page.controller?.setSendWhenApproved(on)
            }

            override fun search(query: String) {
                page.controller?.search(query)
            }

            override fun moreCategories() {
                page.controller?.loadMoreCategories()
            }

            override fun setBurnedOpen(open: Boolean) {
                page.controller?.setBurnedOpen(open)
            }

            override fun moreBurned() {
                page.controller?.loadMoreBurned()
            }

            override fun moreLogins() {
                page.controller?.loadMoreLogins()
            }

            override fun turnOnMailRules() {
                page.controller?.turnOnMailRules()
            }

            override fun gotIndexerNotice(key: String) {
                page.controller?.dismissIndexerNotice(key)
            }
        }
    }
    BurnerHomeFrame(
        ui = ui,
        host = host,
        outbox = viewModel.outbox.shown(),
        records = viewModel.records.shown(),
        deletions = viewModel.deletions.shown(),
        fill = rememberFillRow(),
        actions = actions,
        open = open,
        chosen = chosen,
        onPair = onPair,
    )
    ui?.newInbox?.let { inbox ->
        val inboxActions = actions.inbox
        KitSheet(
            title = stringResource(R.string.burner_new_inbox),
            onDismiss = actions::closeNewInbox,
            foot = { NewInboxFoot(inbox, inboxActions, actions) },
        ) { NewInboxForm(inbox, ui.sendWhenApproved, inboxActions, actions) }
    }
}

/** Burner's home, drawn from state alone. */
@Composable
internal fun BurnerHomeFrame(
    ui: BurnerHomeUi?,
    host: SidecarHostState,
    outbox: OutboxUi?,
    records: RecordsNeed?,
    fill: FillRow,
    actions: BurnerHomeActions,
    open: (BurnerRoute) -> Unit,
    chosen: BurnerRoute? = null,
    onPair: () -> Unit = {},
    deletions: RemovedDeletionsUi? = null,
) {
    val read = ui?.read ?: pageReadOf(host)
    val words = homeWords(read, host, ui)
    val titles = homeTitles()
    val list = rememberLazyListState()
    val scroll = rememberCoroutineScope()
    val newMessage = stringResource(R.string.burner_new_message)
    val settings = stringResource(R.string.burner_settings)
    KitScreen(
        title = stringResource(R.string.tab_burner),
        onBack = null,
        action = if (records == null) null else KitAction(settings, Icons.Outlined.Settings) { open(BurnerRoute.Records) },
        foot = if (ui?.canWrite != true) {
            null
        } else {
            ({ KitButton(KitAction(newMessage) { open(BurnerRoute.Compose()) }, KitWeight.Primary, fill = true) })
        },
    ) {
        KitColumn(state = list) {
            records(records, open)
            removedDeletionsRow(deletions) { open(BurnerRoute.RemovedDeletions) }
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {
                when (ui?.body) {
                    Sdk.SidecarBurnerHomeOff -> mailOff(ui, titles, records, actions, open, chosen)
                    Sdk.SidecarBurnerHomeElsewhere -> {
                        indexerNotice(ui, actions, open)
                        block("elsewhere") { MailElsewhere(ui.receiver, onPair) { open(BurnerRoute.Indexer) } }
                    }
                    Sdk.SidecarBurnerHomeMail -> mail(ui, titles, outbox, records, actions, open, chosen) {
                        scroll.launch { list.animateScrollToItem(0) }
                    }
                    // a body this build does not know is not drawn as an empty mailbox
                    else -> block("unknown") { KitMessage(words.unavailable) }
                }
            }
            if (ui?.body == Sdk.SidecarBurnerHomeMail || ui?.body == Sdk.SidecarBurnerHomeOff && 0 < ui.loginCount) {
                group("fill") { FillPasswordsRow(fill) }
            }
        }
    }
}

/** A record that needs the person, before the mail it may lose. */
private fun KitColumnScope.records(records: RecordsNeed?, open: (BurnerRoute) -> Unit) {
    if (records == null || records.needCount == 0) return
    block("records") {
        KitAttention(
            title = stringResource(R.string.burner_records_fix_count, count(records.needCount)),
            actions = listOf(KitAction(stringResource(R.string.burner_records_fix)) { open(BurnerRoute.Records) }),
        )
    }
}

/** The names of the home's lists, and what each one's button says. */
private class HomeTitles(
    val inboxes: String,
    val addInbox: String,
    val groups: String,
    val newGroup: String,
    val categories: String,
    val newCategory: String,
    val logins: String,
    val addSite: String,
)

@Composable
private fun homeTitles() = HomeTitles(
    inboxes = stringResource(R.string.burner_inboxes),
    addInbox = stringResource(R.string.burner_add_inbox),
    groups = stringResource(R.string.burner_groups),
    newGroup = stringResource(R.string.burner_new_group),
    categories = stringResource(R.string.burner_categories),
    newCategory = stringResource(R.string.burner_new_category),
    logins = stringResource(R.string.burner_logins),
    addSite = stringResource(R.string.burner_category_add_site),
)

private fun KitColumnScope.mail(
    ui: BurnerHomeUi,
    titles: HomeTitles,
    outbox: OutboxUi?,
    records: RecordsNeed?,
    actions: BurnerHomeActions,
    open: (BurnerRoute) -> Unit,
    chosen: BurnerRoute?,
    toCreate: () -> Unit,
) {
    // the addresses and what they hold stay, and everybody is told why no mail comes
    if (ui.turnedOff) block("off") { MailOff(records, turnedOff = true, never = false, inCard = true) { open(BurnerRoute.Records) } }
    indexerNotice(ui, actions, open)
    ui.receiver?.let { receiver -> block("receiver") { ReceiverLine(receiver) } }
    if (ui.startsAtMillis != 0L) block("starts") { KitNote(mailStartsText(ui.startsAtMillis)) }
    ui.mailRules?.let { rules -> block("mail-rules") { MailRulesCard(rules, actions::turnOnMailRules) } }
    ui.create?.let { form -> block("create") { CreateAddress(form, ui.sendWhenApproved, actions) } }
    if (ui.storageFull) {
        block("storage-full") { KitMessage(stringResource(R.string.burner_storage_full), inCard = true) }
    }
    block("top") {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
            KitGroup {
                // before the first address there is nothing to search
                if (ui.create == null && (ui.mailRules == null || 0 < ui.inboxCount)) {
                    KitRow(
                        title = stringResource(R.string.burner_search_hint),
                        leading = { KitRowIcon(Icons.Outlined.Search) },
                        onClick = { open(BurnerRoute.Search()) },
                    )
                }
                // a message that waits for the person comes before their mail
                if (outbox != null && 0 < outbox.count) {
                    KitRow(
                        title = stringResource(R.string.burner_outbox),
                        supporting = outboxState(outbox.state),
                        end = KitEnd.Go(count(outbox.count)),
                        selected = chosen == BurnerRoute.Outbox,
                        onClick = { open(BurnerRoute.Outbox) },
                    )
                }
                IndexerRow(ui, open)
            }
            // neither while it isn't known yet whether the person has an address
            if (ui.create != null || ui.canAddInbox) FirstSuggestion(burner = true, used = ui.canAddInbox, toCreate)
        }
    }
    if (kitTier(ui.categoryCount + ui.inboxCount + ui.groupCount + ui.loginCount) == KitTier.Large) {
        block("filter") { KitListSearch(ui.query, stringResource(R.string.burner_filter_home), actions::search) }
    }
    inboxes(ui, titles, actions, open, chosen)
    groups(ui, titles, actions, open, chosen)
    categories(ui, titles, actions, open, chosen)
    logins(ui, titles, actions, open, chosen)
}

/** Who receives and can read the network's mail while its devices sleep, until the person said Got it to this very notice. */
private fun KitColumnScope.indexerNotice(ui: BurnerHomeUi, actions: BurnerHomeActions, open: (BurnerRoute) -> Unit) {
    val notice = ui.indexerNotice ?: return
    block("indexer-notice") {
        IndexerNoticeCard(notice, onOpen = { open(BurnerRoute.Indexer) }, onGotIt = { actions.gotIndexerNotice(notice.key) })
    }
}

/** Mail is off: that line, and under it the logins the person saved, which stay theirs without any mail. */
private fun KitColumnScope.mailOff(
    ui: BurnerHomeUi,
    titles: HomeTitles,
    records: RecordsNeed?,
    actions: BurnerHomeActions,
    open: (BurnerRoute) -> Unit,
    chosen: BurnerRoute?,
) {
    val alone = ui.loginCount == 0 && ui.addLoginKey.isEmpty() && ui.loginsErrorId.isEmpty()
    if (ui.mailRules != null) {
        block("mail-rules") { MailRulesCard(ui.mailRules, actions::turnOnMailRules) }
    } else {
        block("off") { MailOff(records, ui.turnedOff, ui.loginsNeedMail, inCard = !alone) { open(BurnerRoute.Records) } }
    }
    indexerNotice(ui, actions, open)
    if (KitTier.Small < kitTier(ui.loginCount)) {
        block("filter") { KitListSearch(ui.query, stringResource(R.string.burner_search_title), actions::search) }
    }
    if (ui.loginsErrorId.isNotEmpty()) {
        title(titles.logins)
        block("logins-failed") { LoginsUnread(ui.loginsErrorId, actions) }
    }
    logins(ui, titles, actions, open, chosen)
    if (ui.logins.isEmpty() && 0 < ui.loginCount) {
        block("no-match") { KitMessage(stringResource(R.string.bot_agents_no_match)) }
    }
}

/** The logins no category holds, and every one while mail is off. Each opens on a page of its own (B6). */
private fun KitColumnScope.logins(
    ui: BurnerHomeUi,
    titles: HomeTitles,
    actions: BurnerHomeActions,
    open: (BurnerRoute) -> Unit,
    chosen: BurnerRoute?,
) {
    if (ui.logins.isEmpty() && (0 < ui.loginCount || ui.addLoginKey.isEmpty())) return
    val add = KitAction(titles.addSite) { open(BurnerRoute.Category(ui.addLoginKey, addSite = true)) }
    title(titles.logins, action = add.takeIf { ui.addLoginKey.isNotEmpty() })
    rows(ui.logins, key = { "login:" + it.key }) { login ->
        val route = BurnerRoute.Category(login.pageKey)
        KitRow(
            title = login.title,
            supporting = kitFacts(
                login.username.takeIf { it.isNotEmpty() && it != login.title },
                if (login.state == Sdk.SidecarMailLoginArchived) stringResource(R.string.burner_category_burned) else null,
                holds(login.hasPassword, login.hasPasskey, login.hasCode, login.hasNotes),
            ),
            end = KitEnd.Go(),
            selected = chosen == route,
            onClick = { open(route) },
        )
    }
    more(ui.moreLogins, "", key = "more-logins", onMore = actions::moreLogins)
}

/** Why the saved logins are not here. One this device may not read is not read by trying again. */
@Composable
private fun LoginsUnread(errorId: String, actions: BurnerHomeActions) {
    val notConsented = errorId == Sdk.SidecarMailErrorNotConsented
    KitMessage(
        stringResource(if (notConsented) R.string.burner_logins_not_consented else R.string.burner_logins_failed),
        action = if (notConsented) null else KitAction(stringResource(R.string.retry), onClick = actions::refresh),
        inCard = true,
    )
}

private fun KitColumnScope.inboxes(
    ui: BurnerHomeUi,
    titles: HomeTitles,
    actions: BurnerHomeActions,
    open: (BurnerRoute) -> Unit,
    chosen: BurnerRoute?,
) {
    // before the first address the field above is where one is made
    if (ui.inboxes.isEmpty() && ui.inboxesErrorId.isEmpty()) return
    title(titles.inboxes, action = if (ui.canAddInbox) KitAction(titles.addInbox, onClick = actions::openNewInbox) else null)
    unreadable("inboxes", ui.inboxesErrorId, actions)
    rows(ui.inboxes, key = { "inbox:" + it.key }) { row ->
        val route = if (row.kind == Sdk.SidecarMailInboxAll) BurnerRoute.AllInboxes else BurnerRoute.Inbox(row.address)
        KitRow(
            title = inboxTitle(row),
            supporting = inboxLine(row),
            end = KitEnd.Go(row.unread?.let { unreadText(it) }),
            selected = chosen == route,
            modifier = unreadSpoken(row.unread),
            onClick = { open(route) },
        )
    }
}

private fun KitColumnScope.groups(
    ui: BurnerHomeUi,
    titles: HomeTitles,
    actions: BurnerHomeActions,
    open: (BurnerRoute) -> Unit,
    chosen: BurnerRoute?,
) {
    val none = ui.groupCount == 0 && ui.groupsErrorId.isEmpty()
    // before the first address there is nobody to share one with yet
    if (none && ui.create != null || ui.groups.isEmpty() && ui.query.isNotEmpty()) return
    title(titles.groups, action = if (ui.create == null) KitAction(titles.newGroup) { open(BurnerRoute.NewGroup) } else null)
    unreadable("groups", ui.groupsErrorId, actions)
    if (none) block("groups-none") { KitMessage(stringResource(R.string.burner_groups_empty), inCard = true) }
    rows(ui.groups, key = { "group:" + it.key }) { row ->
        val route = BurnerRoute.Group(row.address)
        KitRow(
            title = inboxTitle(row),
            supporting = if (row.receives) groupPeople(row) else stringResource(R.string.burner_not_receiving),
            supportingLines = 1,
            end = KitEnd.Go(row.unread?.let { unreadText(it) }),
            selected = chosen == route,
            modifier = unreadSpoken(row.unread),
            onClick = { open(route) },
        )
    }
}

private fun KitColumnScope.categories(
    ui: BurnerHomeUi,
    titles: HomeTitles,
    actions: BurnerHomeActions,
    open: (BurnerRoute) -> Unit,
    chosen: BurnerRoute?,
) {
    if (ui.categories.isEmpty() && ui.burned.isEmpty() && ui.query.isNotEmpty()) return
    title(titles.categories, action = KitAction(titles.newCategory) { open(BurnerRoute.NewCategory) })
    unreadable("categories", ui.categoriesErrorId, actions)
    if (ui.loginsErrorId.isNotEmpty()) {
        block("logins") { LoginsUnread(ui.loginsErrorId, actions) }
    }
    if (ui.categoryCount == 0 && ui.categoriesErrorId.isEmpty()) {
        block("categories-none") { KitMessage(stringResource(R.string.burner_categories_empty), inCard = true) }
    }
    categoryRows(ui.categories, ui.codes, open, chosen)
    more(ui.moreCategories, "", key = "more-categories", onMore = actions::moreCategories)
    if (0 < ui.burnedCount) {
        group("burned") {
            KitRow(
                title = pluralStringResource(R.plurals.burner_burned, ui.burnedCount, ui.burnedCount),
                end = KitEnd.Act(
                    KitAction(stringResource(if (ui.burnedOpen) R.string.bittensor_key_hide else R.string.burner_category_show)) { actions.setBurnedOpen(!ui.burnedOpen) },
                ),
            )
        }
        categoryRows(ui.burned, emptyList(), open, chosen)
        more(ui.moreBurned, "", key = "more-burned", onMore = actions::moreBurned)
    }
}

/** One thing in the list of categories: a category, or a live code right under its own. */
private sealed interface CategoryItem {
    data class Of(val row: CategoryRow) : CategoryItem

    // its place among its category's codes, since a key is no place for a code
    class Code(val code: LiveCode, val index: Int) : CategoryItem
}

private fun KitColumnScope.categoryRows(
    rows: List<CategoryRow>,
    codes: List<LiveCode>,
    open: (BurnerRoute) -> Unit,
    chosen: BurnerRoute?,
) {
    val live = codes.groupBy { it.category }
    val items = rows.flatMap { row ->
        listOf(CategoryItem.Of(row)) + live[row.key].orEmpty().mapIndexed { index, code -> CategoryItem.Code(code, index) }
    }
    rows(
        items,
        key = {
            when (it) {
                is CategoryItem.Of -> "category:" + it.row.key
                is CategoryItem.Code -> "code:" + it.index + ":" + it.code.category
            }
        },
    ) { item ->
        when (item) {
            is CategoryItem.Of -> CategoryRowItem(item.row, open, chosen)
            is CategoryItem.Code -> LiveCodeRow(item.code)
        }
    }
}

@Composable
private fun CategoryRowItem(row: CategoryRow, open: (BurnerRoute) -> Unit, chosen: BurnerRoute?) {
    val route = BurnerRoute.Category(row.key)
    val sites = row.sites.joinToString(", ") + if (0 < row.moreSites) ", +" + count(row.moreSites) else ""
    KitRow(
        title = sites.ifEmpty { pageAddress(row.key) },
        supporting = kitFacts(
            if (row.paused) stringResource(R.string.burner_paused) else null,
            pageAddress(row.address).takeIf { row.address != row.key || sites.isNotEmpty() },
            holds(row.hasPassword, row.hasPasskey, row.hasCode, row.hasNotes),
        ),
        end = KitEnd.Go(row.unread?.takeIf { 0 < it.count || it.more }?.let { unreadText(it) }),
        selected = chosen == route,
        modifier = unreadSpoken(row.unread),
        onClick = { open(route) },
    )
}

/** What a login or a category's logins hold, never a value: "Password, Code, Notes". */
@Composable
private fun holds(password: Boolean, passkey: Boolean, code: Boolean, notes: Boolean): String? = listOfNotNull(
    if (password) stringResource(R.string.password_label) else null,
    if (passkey) stringResource(R.string.burner_category_passkey) else null,
    if (code) stringResource(R.string.burner_code) else null,
    if (notes) stringResource(R.string.burner_notes) else null,
).joinToString(", ").ifEmpty { null }

/** A code that arrived by mail: whole, and its copy. A login's own asks for an unlock, in the category (UI-90). */
@Composable
private fun LiveCodeRow(code: LiveCode) {
    val copy = rememberKitCopy()
    val label = stringResource(R.string.burner_code)
    KitRow(
        title = pageAddress(code.text),
        titleStyle = KitType.code,
        end = KitEnd.Act(KitAction(stringResource(R.string.burner_copy_code)) { copy(label, code.code, true) }),
    )
}

/** A list that could not be read says so in its own place, and the others stay. */
private fun KitColumnScope.unreadable(key: String, errorId: String, actions: BurnerHomeActions) {
    if (errorId.isEmpty()) return
    block("$key-failed") {
        KitMessage(
            stringResource(R.string.load_failed),
            action = KitAction(stringResource(R.string.retry), onClick = actions::refresh),
            inCard = true,
        )
    }
}

/**
 * Whether an indexer receives the mail. Where none stands, mail waits for
 * nobody, so the row says what to do; one whose state is not known offers
 * nothing but its page.
 */
@Composable
private fun IndexerRow(ui: BurnerHomeUi, open: (BurnerRoute) -> Unit) {
    val title = when (ui.indexer) {
        Sdk.SidecarMailIndexerStanding -> R.string.burner_indexer_standing
        Sdk.SidecarMailIndexerNone -> R.string.burner_indexer_not_set_up
        Sdk.SidecarMailIndexerLoading -> R.string.burner_indexer
        else -> R.string.burner_indexer_unknown
    }
    val none = ui.indexer == Sdk.SidecarMailIndexerNone
    KitRow(
        title = stringResource(title),
        supporting = if (none && ui.indexerAsk == Sdk.SidecarBurnerAskAdmin) stringResource(R.string.burner_indexer_ask) else null,
        end = when {
            ui.indexer == Sdk.SidecarMailIndexerLoading -> KitEnd.Busy(stringResource(R.string.loading))
            none && ui.indexerAsk == Sdk.SidecarBurnerAskSetUp -> KitEnd.Go(stringResource(R.string.burner_indexer_set_up))
            else -> KitEnd.Go()
        },
        onClick = { open(BurnerRoute.Indexer) },
    )
}

/**
 * In the place of Create your address, and of turning mail on: why nobody in
 * this network has an address yet, and who changes that.
 */
@Composable
private fun MailRulesCard(rules: NetworkMailRules, onTurnOn: () -> Unit) {
    KitGroup {
        Column(Modifier.padding(KitSpace.edge), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            Text(stringResource(mailRulesText(rules.stateId)), style = KitType.detail, color = TextMuted)
            if (rules.stateId == Sdk.SidecarMailRulesTurnOn) {
                if (rules.pausesDevices) KitNote(stringResource(R.string.burner_rules_older_devices))
                if (rules.errorId.isNotEmpty()) {
                    val offline = rules.errorId == Sdk.SidecarMailRulesErrorOffline
                    Text(
                        stringResource(if (offline) R.string.compute_pay_offline else R.string.burner_rules_failed),
                        style = KitType.detail,
                        color = KitTone.Caution.text,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                KitButton(
                    KitAction(stringResource(R.string.burner_rules_turn_on_button), enabled = rules.canTurnOn, onClick = onTurnOn),
                    KitWeight.Primary,
                    fill = true,
                    busy = rules.turningOn,
                )
            }
        }
    }
}

private fun mailRulesText(stateId: String): Int = when (stateId) {
    Sdk.SidecarMailRulesTurnOn -> R.string.burner_rules_turn_on
    Sdk.SidecarMailRulesAskAdmin -> R.string.burner_rules_ask_admin
    Sdk.SidecarMailRulesWait -> R.string.burner_rules_wait
    Sdk.SidecarMailRulesPolicy -> R.string.burner_rules_policy
    // one this build does not know
    else -> R.string.burner_unavailable
}

/** B2: the person's first address. */
@Composable
private fun CreateAddress(form: AddressForm, sendWhenApproved: Boolean?, actions: BurnerHomeActions) {
    KitGroup {
        Column(Modifier.padding(KitSpace.edge), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            Text(
                stringResource(R.string.burner_create_title),
                style = KitType.body,
                color = TextPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(R.string.burner_create_line), style = KitType.detail, color = TextMuted)
            AddressField(form, actions.address)
            AddressCreateButton(form, R.string.burner_create_button, actions.address)
        }
        if (sendWhenApproved != null) SendWhenApprovedRow(sendWhenApproved, actions::setSendWhenApproved)
    }
}

/** B9: another address, what it is called, and whether All inboxes takes its mail. */
@Composable
private fun NewInboxForm(inbox: NewInbox, sendWhenApproved: Boolean?, address: AddressActions, actions: BurnerHomeActions) {
    // the controller has it: one that was saved with the page could stand in the next form, which has none
    var name by remember { mutableStateOf(TextFieldValue(inbox.displayName)) }
    val made = inbox.settings != Sdk.SidecarNewInboxSettingsNone
    Column(Modifier.imePadding(), verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
        if (!made) AddressField(inbox.form, address)
        URTextInput(
            value = name,
            onValueChange = { next ->
                name = next
                actions.setInboxSettings(next.text, inbox.inAllInboxes)
            },
            label = stringResource(R.string.burner_inbox_name),
            enabled = !inbox.form.creating,
        )
        KitGroup {
            KitRow(
                title = stringResource(R.string.burner_inbox_in_all),
                end = KitEnd.Switch(inbox.inAllInboxes) { actions.setInboxSettings(name.text, it) },
                enabled = !inbox.form.creating,
            )
            if (!made && sendWhenApproved != null) SendWhenApprovedRow(sendWhenApproved, actions::setSendWhenApproved)
        }
        if (inbox.settings == Sdk.SidecarNewInboxSettingsFailed) {
            KitMessage(stringResource(R.string.burner_inbox_settings_failed), inCard = true)
        }
    }
}

@Composable
private fun NewInboxFoot(inbox: NewInbox, address: AddressActions, actions: BurnerHomeActions) {
    if (inbox.settings == Sdk.SidecarNewInboxSettingsNone) {
        AddressCreateButton(inbox.form, R.string.burner_create_inbox, address)
    } else {
        // the inbox stands: only its settings are sent again
        KitButton(
            KitAction(stringResource(R.string.retry), onClick = actions::saveInboxSettings),
            KitWeight.Primary,
            fill = true,
            busy = inbox.settings == Sdk.SidecarNewInboxSettingsSaving,
        )
    }
}

/** A new inbox's sheet without its window, for a screenshot. */
@Composable
internal fun ColumnScope.NewInboxContent(inbox: NewInbox, sendWhenApproved: Boolean? = null) {
    val actions = object : BurnerHomeActions {}
    KitSheetContent(
        stringResource(R.string.burner_new_inbox),
        foot = { NewInboxFoot(inbox, actions.inbox, actions) },
    ) { NewInboxForm(inbox, sendWhenApproved, actions.inbox, actions) }
}

/** The mail is off for the network: who turned it off, what mail gives where there never was any, and the way to turn it on. */
@Composable
private fun MailOff(records: RecordsNeed?, turnedOff: Boolean, never: Boolean, inCard: Boolean, onRecords: () -> Unit) {
    val words = stringResource(if (turnedOff) R.string.burner_mail_turn_on_again else R.string.burner_records_enable)
    val turnOn = if (records?.canTurnOn == true) KitAction(words, onClick = onRecords) else null
    if (turnedOff) {
        val off = stringResource(R.string.burner_mail_turned_off)
        // nothing is said of who may until the records say it
        val ask = if (records == null || records.canTurnOn || records.turningOn) null else stringResource(R.string.burner_mail_turned_off_ask)
        KitMessage(listOfNotNull(off, ask).joinToString(" "), action = turnOn, inCard = inCard)
    } else if (never) {
        KitAttention(
            title = stringResource(R.string.burner_mail_off),
            body = stringResource(R.string.burner_mail_off_gives),
            actions = listOfNotNull(turnOn),
        )
    } else {
        KitMessage(stringResource(R.string.burner_mail_off), action = turnOn, inCard = inCard)
    }
}

/**
 * The mail is on another device that this one can't read yet: its name, and
 * the two ways on. Never Create your address, since the person may have one.
 */
@Composable
internal fun MailElsewhere(receiver: MailReceiver?, onPair: () -> Unit, onStore: () -> Unit) {
    KitAttention(
        title = stringResource(R.string.burner_provider_elsewhere, receiverName(receiver)),
        body = stringResource(R.string.burner_provider_pair_or_store),
        actions = listOfNotNull(
            if (receiver?.canPair == true) KitAction(stringResource(R.string.burner_provider_pair), onClick = onPair) else null,
            if (receiver?.canStoreIndexer == true) KitAction(stringResource(R.string.burner_provider_store), onClick = onStore) else null,
        ),
    )
}

/** Whose device the mail shown is on: "Live from sam-laptop", or that it is away and since when. */
@Composable
internal fun ReceiverLine(receiver: MailReceiver) {
    val name = receiverName(receiver)
    val away = if (receiver.offlineSinceMillis == 0L) {
        null
    } else {
        stringResource(R.string.widget_updated_ago, pageTime(receiver.offlineSinceMillis))
    }
    KitNote(
        if (receiver.online) {
            stringResource(R.string.burner_live_from, name)
        } else {
            kitFacts(stringResource(R.string.burner_search_device_offline, name), away).orEmpty()
        },
    )
}

@Composable
private fun receiverName(receiver: MailReceiver?): String =
    receiver?.name.orEmpty().ifEmpty { stringResource(R.string.burner_provider_other_device) }

@Composable
private fun homeWords(read: PageRead, host: SidecarHostState, ui: BurnerHomeUi?): KitReadWords = pageWords(
    read = read,
    host = host,
    empty = stringResource(R.string.burner_not_ready),
    failed = stringResource(R.string.burner_unavailable),
    unavailable = if (ui == null) null else stringResource(R.string.burner_unavailable),
)

@Composable
private fun inboxTitle(row: InboxRow): String = when {
    row.kind == Sdk.SidecarMailInboxAll -> stringResource(R.string.burner_all_inboxes)
    row.name.isNotEmpty() && row.name != row.address -> row.name
    else -> pageAddress(row.address)
}

@Composable
private fun inboxLine(row: InboxRow): String? = kitFacts(
    pageAddress(row.address).takeIf { row.name.isNotEmpty() && row.name != row.address },
    when {
        !row.receives -> stringResource(R.string.burner_not_receiving)
        row.kind == Sdk.SidecarMailInboxMain -> stringResource(R.string.burner_inbox_main)
        row.kind == Sdk.SidecarMailInboxAgent -> stringResource(R.string.burner_inbox_agent)
        row.kind == Sdk.SidecarMailInboxAdmin ->
            stringResource(R.string.burner_inbox_admin, pageAddress("postmaster@"), pageAddress("abuse@"))
        else -> null
    },
)

/** A group's people: "you, dana, 2 others". */
@Composable
internal fun groupPeople(row: InboxRow): String {
    val named = listOfNotNull(if (row.you) stringResource(R.string.burner_group_you) else null) + row.people
    return when {
        named.isEmpty() && row.others == 0 -> stringResource(R.string.burner_group_nobody)
        named.isEmpty() -> pluralStringResource(R.plurals.burner_group_people, row.others, row.others)
        row.others == 0 -> named.joinToString(", ")
        else -> (named + pluralStringResource(R.plurals.burner_group_others, row.others, row.others)).joinToString(", ")
    }
}

/** "8", or "999+" where there are more than were counted. */
@Composable
internal fun unreadText(unread: MailCount): String = count(unread.count) + if (unread.more) "+" else ""

@Composable
internal fun unreadSpoken(unread: MailCount?): Modifier {
    if (unread == null) return Modifier
    val spoken = pluralStringResource(R.plurals.burner_unread, unread.count, unread.count)
    return Modifier.semantics { stateDescription = spoken }
}

@Composable
internal fun count(count: Int): String = remember(count) { NumberFormat.getIntegerInstance().format(count) }
