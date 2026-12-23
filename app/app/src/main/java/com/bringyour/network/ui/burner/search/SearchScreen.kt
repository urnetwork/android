package com.bringyour.network.ui.burner.search

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.SecretField
import com.bringyour.network.ui.burner.SecretKind
import com.bringyour.network.ui.burner.mail.SenderCircle
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFilters
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class SearchViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val search = sidecarPage(host, access, { sidecar, api -> sidecar.openMailSearchViewController(api) }, ::searchController)

    // the way back from a message is to the same search, not to where it began
    private var begun: Any? = null

    fun begin(place: BurnerRoute.Search) {
        val controller = search.controller ?: return
        if (begun === controller) return
        begun = controller
        controller.setScope(place.address, place.groupRepoId, place.category)
    }
}

internal interface SearchActions {
    fun refresh() = Unit
    fun setText(text: String) = Unit
    fun setScope(scope: SearchScope?) = Unit
    fun setTime(time: String) = Unit
    fun searchOlder() = Unit
    fun allowDownload(download: SearchDownload) = Unit
    fun more() = Unit
    fun answerNotice(number: Long, allow: Boolean) = Unit
}

/** The search of mail and categories (B5), in the place it was opened from until the person widens it. */
@Composable
internal fun SearchScreen(place: BurnerRoute.Search, viewModel: SearchViewModel, onBack: () -> Unit, open: (BurnerRoute) -> Unit) {
    val page = viewModel.search
    val host by viewModel.hostState.collectAsState()
    LaunchedEffect(page.holder) { viewModel.begin(place) }
    val actions = remember(viewModel) {
        object : SearchActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun setText(text: String) {
                page.controller?.setText(text)
            }

            override fun setScope(scope: SearchScope?) {
                page.controller?.setScope(scope?.address.orEmpty(), scope?.groupRepoId.orEmpty(), scope?.category.orEmpty())
            }

            override fun setTime(time: String) {
                page.controller?.setTime(time)
            }

            override fun searchOlder() {
                page.controller?.searchOlder()
            }

            override fun allowDownload(download: SearchDownload) {
                page.controller?.allowDownload(download.number, download.byteCount)
            }

            override fun more() {
                page.controller?.loadMore()
            }

            override fun answerNotice(number: Long, allow: Boolean) {
                page.controller?.answerNotice(number, allow)
            }
        }
    }
    // what was typed is gone once the person leaves
    val leave = {
        page.controller?.clear()
        onBack()
    }
    BackHandler(onBack = leave)
    SearchFrame(page.shown(), host, actions, leave, open)
}

/** The search, drawn from state alone. */
@Composable
internal fun SearchFrame(
    ui: SearchUi?,
    host: SidecarHostState,
    actions: SearchActions,
    onBack: () -> Unit,
    open: (BurnerRoute) -> Unit = {},
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    if (choosing && ui != null) {
        ScopePicker(ui, onBack = { choosing = false }) { scope ->
            choosing = false
            actions.setScope(scope)
        }
        return
    }
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.burner_search_unavailable),
        failed = stringResource(R.string.burner_search_unavailable),
        unavailable = stringResource(R.string.burner_search_unavailable),
    )
    KitScreen(title = stringResource(R.string.burner_search_title), onBack = onBack, modifier = Modifier.imePadding()) {
        val status = ui?.let { searchStatus(it) }
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh) {
                if (ui == null) return@read
                block("field") { SearchField(ui, actions) { choosing = true } }
                if (status != null) note(status, key = "status")
                searchAsks(ui, actions)
                rows(ui.categories, key = { "category:" + it.key }) { category ->
                    KitRow(title = category.name, end = KitEnd.Go(), onClick = { open(BurnerRoute.Category(category.category)) })
                }
                matches(ui, open)
                more(ui.more, "", key = "matches-more", onMore = actions::more)
                searchEnd(ui, actions)
            }
        }
    }
}

// what of the chips is the place, beside the times
private const val WHERE = "where"

@Composable
private fun SearchField(ui: SearchUi, actions: SearchActions, onScope: () -> Unit) {
    // the field is made anew with nothing in it
    var clears by remember { mutableIntStateOf(0) }
    val place = ui.scopeName
    val label = if (place.isEmpty()) {
        stringResource(R.string.burner_search_hint)
    } else {
        stringResource(R.string.burner_search_one, pageAddress(place))
    }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
        key(clears) {
            SecretField(
                label = label,
                begins = if (clears == 0) ui.text else "",
                onEdit = actions::setText,
                enabled = true,
                kind = SecretKind.Search,
            )
        }
        if (ui.text.isNotEmpty()) {
            KitButton(
                KitAction(stringResource(R.string.clear)) {
                    clears += 1
                    actions.setText("")
                },
                KitWeight.Text,
            )
        }
        KitFilters(
            options = listOf(
                KitOption(WHERE, if (place.isEmpty()) stringResource(R.string.burner_search_inboxes_categories) else pageAddress(place)),
                KitOption(Sdk.SidecarMailSearchWeek, stringResource(R.string.burner_search_past_week)),
                KitOption(Sdk.SidecarMailSearchMonth, stringResource(R.string.burner_search_past_month)),
                KitOption(Sdk.SidecarMailSearchYear, stringResource(R.string.burner_search_past_year)),
            ),
            selected = setOfNotNull(WHERE.takeIf { place.isNotEmpty() }, ui.time.ifEmpty { null }),
            onToggle = { chip ->
                when (chip) {
                    WHERE -> onScope()
                    // the time that is on goes off: any time
                    ui.time -> actions.setTime(Sdk.SidecarMailSearchAnyTime)
                    else -> actions.setTime(chip)
                }
            },
        )
    }
}

/** What was searched, by what, and how much of it shows. */
@Composable
private fun searchStatus(ui: SearchUi): String? {
    if (ui.text.isBlank() || !(ui.done || ui.searching || ui.matches.isNotEmpty())) return null
    return kitFacts(
        stringResource(if (ui.older) R.string.burner_search_older_status else R.string.burner_search_recent),
        when (ui.remote) {
            Sdk.SidecarSearchRemoteStateAnswered, Sdk.SidecarSearchRemoteStatePartial ->
                stringResource(R.string.burner_search_indexer_answered)
            Sdk.SidecarSearchRemoteStateFallback, Sdk.SidecarSearchRemoteStateOff ->
                stringResource(R.string.burner_search_fallback_local)
            else -> null
        },
        if (ui.matches.isEmpty()) null else stringResource(R.string.burner_search_matches, ui.matches.size),
    )
}

/** What the search waits for, above what it found: the person's answer, a download they allow, or the network. */
private fun KitColumnScope.searchAsks(ui: SearchUi, actions: SearchActions) {
    if (ui.errorId.isNotEmpty()) {
        block("error") {
            KitMessage(
                stringResource(R.string.burner_search_unavailable),
                action = KitAction(stringResource(R.string.retry), onClick = actions::refresh),
                inCard = true,
            )
        }
    }
    if (ui.groupUnavailable) block("group") { KitMessage(stringResource(R.string.burner_group_unavailable), inCard = true) }
    ui.notice?.let { notice -> block("notice") { NoticeCard(notice, actions) } }
    ui.download?.let { download ->
        block("download") {
            KitAttention(
                title = stringResource(R.string.burner_search_older),
                body = kitFacts(
                    stringResource(R.string.burner_search_metered),
                    Formatter.formatShortFileSize(LocalContext.current, download.byteCount),
                ),
                actions = listOf(KitAction(stringResource(R.string.burner_search_download)) { actions.allowDownload(download) }),
            )
        }
    }
    when (ui.waiting) {
        "" -> Unit
        "update" -> block("waiting") { KitMessage(stringResource(R.string.burner_search_update), inCard = true) }
        else -> block("waiting") {
            KitMessage(
                stringResource(R.string.sidecar_state_offline),
                action = KitAction(stringResource(R.string.retry), onClick = actions::refresh),
                inCard = true,
            )
        }
    }
}

/** Another person's device: who has it, whose inbox it would search, and that it sees the words typed. */
@Composable
private fun NoticeCard(notice: SearchNotice, actions: SearchActions) {
    val own = KitAction(stringResource(R.string.burner_search_own_devices), enabled = !notice.task.running) {
        actions.answerNotice(notice.number, false)
    }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        KitAttention(
            title = stringResource(R.string.burner_search_older),
            body = if (notice.canAllow) {
                stringResource(R.string.burner_search_notice, notice.device, notice.member, pageAddress(notice.inbox))
            } else {
                stringResource(R.string.burner_search_notice_unavailable)
            },
            actions = if (notice.canAllow) {
                val allow = KitAction(stringResource(R.string.burner_search_title), enabled = !notice.task.running) {
                    actions.answerNotice(notice.number, true)
                }
                listOf(allow, own)
            } else {
                listOf(own)
            },
        )
        if (notice.task.state == Sdk.SidecarMailTaskRefused || notice.task.state == Sdk.SidecarMailTaskUnknown) {
            KitNote(stringResource(R.string.please_try_again))
        }
    }
}

private fun KitColumnScope.matches(ui: SearchUi, open: (BurnerRoute) -> Unit) {
    val row: @Composable (Match) -> Unit = { match -> MatchRow(match, ui.grouped) { open(BurnerRoute.Message(match.messageId)) } }
    if (!ui.grouped) {
        rows(ui.matches, key = { "match:" + it.key }, row = row)
        return
    }
    var start = 0
    while (start < ui.matches.size) {
        val name = ui.matches[start].inboxName
        var end = start
        while (end < ui.matches.size && ui.matches[end].inboxName == name) end += 1
        if (name.isNotEmpty()) title(pageAddress(name), key = "inbox:$start")
        rows(ui.matches.subList(start, end), key = { "match:" + it.key }, row = row)
        start = end
    }
}

@Composable
private fun MatchRow(match: Match, grouped: Boolean, onOpen: () -> Unit) {
    val state = when (match.state) {
        Sdk.SidecarSearchHitNear -> kitFacts(stringResource(R.string.burner_search_close_match), match.correction.ifEmpty { null })
        Sdk.SidecarSearchHitVerified ->
            if (match.by.isEmpty()) null else stringResource(R.string.burner_search_verified_by, match.by)
        Sdk.SidecarSearchHitConfirmed -> null
        else -> stringResource(R.string.burner_search_possible_match)
    }
    val facts = kitFacts(state, match.inboxName.takeIf { !grouped && it.isNotEmpty() }?.let { pageAddress(it) })
    KitRow(
        title = match.senderName.ifEmpty { match.senderAddress }.ifEmpty { stringResource(R.string.burner_no_sender) },
        supporting = listOfNotNull(
            match.subject.ifEmpty { stringResource(R.string.burner_no_subject) },
            match.snippet.ifEmpty { null },
            facts,
        ).joinToString("\n"),
        supportingLines = 4,
        end = if (match.timeMillis == 0L) KitEnd.None else KitEnd.Value(pageTime(match.timeMillis)),
        leading = { SenderCircle(match.senderInitial, match.senderColor) },
        onClick = onOpen,
    )
}

/** Under the matches: what was not looked at, that there were none, and the way to older mail. */
private fun KitColumnScope.searchEnd(ui: SearchUi, actions: SearchActions) {
    if (ui.searching && ui.matches.isEmpty()) block("searching") { KitSkeleton(3) }
    if (ui.indexerOffline && ui.text.isNotBlank()) {
        block("indexer") {
            KitNote(
                if (ui.indexerOfflineName.isEmpty()) {
                    stringResource(R.string.burner_search_indexer_offline)
                } else {
                    stringResource(R.string.burner_search_device_offline, ui.indexerOfflineName)
                },
            )
        }
    }
    for (name in ui.unmatchedBy) block("unmatched:$name") { KitNote(stringResource(R.string.burner_search_unmatched_by, name)) }
    if (ui.limited && !ui.groupUnavailable) block("limited") { KitNote(stringResource(R.string.burner_search_scope_limited)) }
    val none = ui.done && ui.matches.isEmpty() && ui.categories.isEmpty() && ui.errorId.isEmpty() && ui.waiting.isEmpty() &&
        ui.download == null && !ui.limited
    if (none) block("none") { KitMessage(stringResource(R.string.burner_search_no_matches)) }
    if (ui.canSearchOlder) {
        block("older") { KitButton(KitAction(stringResource(R.string.burner_search_older), onClick = actions::searchOlder), KitWeight.Secondary) }
    }
}

/** The places the search can be kept to: everything, an inbox, a group or a category. */
@Composable
private fun ScopePicker(ui: SearchUi, onBack: () -> Unit, onScope: (SearchScope?) -> Unit) {
    BackHandler(onBack = onBack)
    KitScreen(title = stringResource(R.string.burner_search_inboxes_categories), onBack = onBack) {
        KitColumn {
            group("all") {
                KitRow(
                    title = stringResource(R.string.burner_search_all),
                    end = KitEnd.Choice(ui.scopeName.isEmpty()),
                    onClick = { onScope(null) },
                )
            }
            rows(ui.scopes, key = { it.key }) { scope ->
                KitRow(title = pageAddress(scope.name), end = KitEnd.Choice(scope.name == ui.scopeName), onClick = { onScope(scope) })
            }
        }
    }
}
