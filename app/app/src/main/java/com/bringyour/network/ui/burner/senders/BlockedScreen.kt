package com.bringyour.network.ui.burner.senders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.burner.BurnerRoute
import com.bringyour.network.ui.burner.LinkSheet
import com.bringyour.network.ui.burner.SecureWindow
import com.bringyour.network.ui.burner.count
import com.bringyour.network.ui.burner.rules.mailRuleName
import com.bringyour.network.ui.burner.taskWords
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFilters
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class BlockedViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val blocked = sidecarPage(
        host, access, { sidecar, api -> sidecar.openMailBlockedViewController(api) }, ::blockedController,
        isLoading = { it.read.isLoading },
    )
}

/** What Blocked senders asks for. */
internal interface BlockedActions {
    fun refresh() = Unit
    fun search(query: String) = Unit
    fun filter(filter: String) = Unit
    fun more() = Unit
    fun unblock(key: String) = Unit

    /** A list that a rule left: true keeps it from every rule, false gives it back to them. */
    fun keep(key: String, keep: Boolean) = Unit
}

/** Every sender the person decided on (B25). */
@Composable
internal fun BlockedScreen(filter: String, viewModel: BlockedViewModel, onBack: () -> Unit, open: (BurnerRoute) -> Unit) {
    SecureWindow()
    val page = viewModel.blocked
    val host by viewModel.hostState.collectAsState()
    LaunchedEffect(page.holder, filter) { if (filter.isNotEmpty()) page.controller?.show(filter) }
    val actions = remember(viewModel) {
        object : BlockedActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun search(query: String) {
                page.controller?.search(query)
            }

            override fun filter(filter: String) {
                page.controller?.setFilter(filter)
            }

            override fun more() {
                page.controller?.loadMore()
            }

            override fun unblock(key: String) {
                page.controller?.unblock(key)
            }

            override fun keep(key: String, keep: Boolean) {
                page.controller?.keep(key, keep)
            }
        }
    }
    BlockedFrame(page.shown(), host, actions, onBack, open)
}

/** Blocked senders, drawn from state alone. */
@Composable
internal fun BlockedFrame(
    ui: BlockedUi?,
    host: SidecarHostState,
    actions: BlockedActions,
    onBack: () -> Unit,
    open: (BurnerRoute) -> Unit = {},
) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.burner_cleanup_empty),
        failed = stringResource(R.string.load_failed),
    )
    val capacity = stringResource(R.string.burner_cleanup_capacity, count(ui?.blockedCount ?: 0))
    val limit = stringResource(R.string.burner_cleanup_limit)
    var openKey by rememberSaveable { mutableStateOf("") }
    // the sender's own page, asked about before it opens
    var asked by remember { mutableStateOf("") }
    KitScreen(title = stringResource(R.string.burner_cleanup_history), onBack = onBack) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {
                if (ui == null) return@read
                note(if (ui.full) limit else capacity, key = "capacity")
                rows(ui.oldest, key = { "oldest:" + it.key }) { row -> BlockedLine(row) { openKey = row.key } }
                if (ui.canSearch) {
                    block("search") {
                        var query by remember { mutableStateOf(TextFieldValue()) }
                        KitSearch(
                            value = query,
                            onChange = { next ->
                                query = next
                                actions.search(next.text)
                            },
                            label = stringResource(R.string.burner_search_title),
                        )
                    }
                    block("filters") { BlockedFilters(ui, actions) }
                }
                rows(ui.rows, key = { it.key }) { row -> BlockedLine(row) { openKey = row.key } }
                more(ui.more, "", onMore = actions::more)
            }
        }
    }
    (ui?.rows.orEmpty() + ui?.oldest.orEmpty()).firstOrNull { it.key == openKey }?.let { row ->
        KitSheet(title = row.name, onDismiss = { openKey = "" }, foot = { BlockedFoot(row, ui?.canChange == true, actions, open) { openKey = "" } }) {
            BlockedDetail(row) { url ->
                openKey = ""
                asked = url
            }
        }
    }
    if (asked.isNotEmpty()) LinkSheet(asked, "") { asked = "" }
}

@Composable
private fun BlockedFilters(ui: BlockedUi, actions: BlockedActions) {
    KitFilters(
        options = listOfNotNull(
            KitOption(Sdk.SidecarMailBlockedFilterAll, stringResource(R.string.burner_all)),
            KitOption(Sdk.SidecarMailBlockedFilterBlocked, stringResource(R.string.blocked) + " " + count(ui.blockedCount)),
            KitOption(Sdk.SidecarMailBlockedFilterKept, stringResource(R.string.burner_cleanup_kept) + " " + count(ui.keptCount)),
            KitOption(Sdk.SidecarMailBlockedFilterUnblocked, stringResource(R.string.burner_cleanup_unblocked) + " " + count(ui.unblockedCount)),
            if (ui.ruleCount == 0) null else KitOption(Sdk.SidecarMailBlockedFilterRule, stringResource(R.string.burner_rule_filter) + " " + count(ui.ruleCount)),
        ),
        selected = setOf(ui.filter),
        onToggle = actions::filter,
    )
}

@Composable
private fun BlockedLine(row: BlockedRow, onOpen: () -> Unit) {
    KitRow(
        title = row.name,
        supporting = kitFacts(
            stringResource(stateWord(row.state)),
            mailRuleName(row.ruleId)?.let { stringResource(R.string.burner_rule_by, stringResource(it)) },
            if (row.failureId.isEmpty()) null else stringResource(failureWord(row.failureId)),
            taskWords(row.task, R.string.burner_group_write_unknown) { R.string.burner_unavailable },
        ),
        end = if (row.task.running) KitEnd.Busy(row.name) else KitEnd.Go(),
        onClick = onOpen,
    )
}

/** What was decided, and before a list is unblocked that it may not send again by itself. */
@Composable
internal fun BlockedDetail(row: BlockedRow, onPage: (url: String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        KitNote(
            kitFacts(
                stringResource(kindWord(row.kind)),
                stringResource(stateWord(row.state)),
                if (row.timeMillis == 0L) null else pageTime(row.timeMillis),
            ).orEmpty(),
        )
        mailRuleName(row.ruleId)?.let { KitNote(stringResource(R.string.burner_rule_by, stringResource(it))) }
        if (row.kept) KitNote(stringResource(R.string.burner_rule_kept))
        if (row.failureId.isNotEmpty()) KitNote(stringResource(failureWord(row.failureId)))
        if (row.canUnblock && row.kind == "list") KitNote(stringResource(R.string.burner_cleanup_warning))
        if (row.unsubscribeUrl.isNotEmpty()) {
            KitButton(KitAction(stringResource(R.string.burner_cleanup_website)) { onPage(row.unsubscribeUrl) }, KitWeight.Text)
        }
        if (row.subscribeUrl.isNotEmpty() && (row.canUnblock || row.canSubscribe)) {
            KitButton(KitAction(stringResource(R.string.burner_cleanup_subscribe)) { onPage(row.subscribeUrl) }, KitWeight.Text)
        }
    }
}

@Composable
private fun BlockedFoot(
    row: BlockedRow,
    canChange: Boolean,
    actions: BlockedActions,
    open: (BurnerRoute) -> Unit,
    onClose: () -> Unit,
) {
    if (row.canUnblock) {
        KitButton(
            KitAction(stringResource(R.string.burner_cleanup_unblock), enabled = canChange && !row.task.running) {
                onClose()
                actions.unblock(row.key)
            },
            KitWeight.Primary,
            fill = true,
        )
    }
    if (row.canKeep || row.kept) {
        KitButton(
            KitAction(stringResource(if (row.kept) R.string.burner_rule_let else R.string.burner_rule_keep), enabled = canChange && !row.task.running) {
                onClose()
                actions.keep(row.key, !row.kept)
            },
            KitWeight.Primary,
            fill = true,
        )
    }
    if (row.changeTo.isNotEmpty()) {
        KitButton(
            KitAction(stringResource(choiceWord(row.changeTo)), enabled = canChange) {
                onClose()
                open(BurnerRoute.ChangeSender(row.key, row.changeTo))
            },
            KitWeight.Secondary,
            fill = true,
        )
    }
}
