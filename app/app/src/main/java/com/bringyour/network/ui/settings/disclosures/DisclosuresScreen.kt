package com.bringyour.network.ui.settings.disclosures

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAskedPage
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAskedPage
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** What Disclosures asks for. The detail's version goes with an acknowledgment, so it is of the words the person read. */
internal interface DisclosuresActions {
    fun refresh() = Unit
    fun older() = Unit
    fun newer() = Unit
    fun open(row: DisclosureRow) = Unit
    fun closeDetail() = Unit
    fun acknowledge(detail: DisclosureDetail) = Unit
}

/**
 * Settings > Disclosures: what each service could expose, the person's own
 * and, for who may give them, the network's.
 */
@Composable
internal fun DisclosuresScreen(
    viewModel: DisclosuresViewModel,
    onBack: () -> Unit,
    // the one that another page leads to, by its id, and goes back from
    opens: String = "",
) {
    val page = viewModel.disclosures
    var opened by rememberSaveable(opens) { mutableStateOf(false) }
    val controller = page.controller
    LaunchedEffect(controller) {
        if (controller == null || opens.isEmpty() || opened) return@LaunchedEffect
        opened = true
        controller.openDisclosure(opens)
    }
    val host by viewModel.hostState.collectAsState()
    val leave by rememberUpdatedState(onBack)
    val actions = remember(viewModel, opens) {
        object : DisclosuresActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun older() {
                page.controller?.loadOlder()
            }

            override fun newer() {
                page.controller?.loadNewer()
            }

            override fun open(row: DisclosureRow) {
                page.controller?.open(row.key)
            }

            override fun closeDetail() {
                if (opens.isEmpty()) page.controller?.closeDetail() else leave()
            }

            override fun acknowledge(detail: DisclosureDetail) {
                page.controller?.acknowledge(detail.version)
            }
        }
    }
    DisclosuresFrame(page.shown(), host, actions, onBack)
}

/** The page in its frame, drawn from state alone. */
@Composable
internal fun DisclosuresFrame(ui: DisclosuresUi?, host: SidecarHostState, actions: DisclosuresActions, onBack: () -> Unit) {
    val detail = ui?.detail
    KitPanes(
        detail = if (detail == null) null else ({ DisclosurePane(detail, ui.noticeId, actions) }),
        onCloseDetail = actions::closeDetail,
        list = { DisclosureList(ui, host, actions, onBack) },
    )
}

@Composable
private fun DisclosureList(ui: DisclosuresUi?, host: SidecarHostState, actions: DisclosuresActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.disclosures_empty),
        failed = stringResource(R.string.disclosures_failed),
    )
    // the network's group shows only for a person who may give it, and names itself only beside the person's
    val network = ui?.networkRead?.shown?.body
    val partial = if (network == KitBody.Failed) stringResource(R.string.disclosures_network_failed) else null
    val notice = if (ui?.detail == null) disclosureNotice(ui?.noticeId.orEmpty()) else null
    val groups = mapOf(
        Sdk.SidecarDisclosureGroupPerson to stringResource(R.string.disclosures_yours),
        Sdk.SidecarDisclosureGroupNetwork to stringResource(R.string.your_network),
    )
    KitScreen(title = stringResource(R.string.disclosures_title), onBack = onBack) {
        KitWindowList(
            window = ui?.rows ?: noDisclosures,
            failed = words.failed,
            onOlder = actions::older,
            onNewer = actions::newer,
            groupTitle = { groups[it] ?: it },
            head = {
                notice?.let { note(it, key = "notice") }
                partial?.let { note(it, key = "network-failed") }
                read(read.shown, words, onRetry = actions::refresh) {}
            },
        ) { row -> DisclosureItem(row, selected = row.key == ui?.detail?.key) { actions.open(row) } }
    }
}

private val noDisclosures = KitWindow<DisclosureRow>(emptyList(), KitNewest.First)

/** A service, what it could expose in its one line, and a chip only where the person has something to read. */
@Composable
private fun DisclosureItem(row: DisclosureRow, selected: Boolean, onOpen: () -> Unit) {
    val updated = if (row.changed) stringResource(R.string.settings_disclosure_changed) else null
    val needed = row.standingId == Sdk.SidecarDisclosureNeeded
    val subject = disclosureSubject(row.disclosureId)
    // one without a name goes by its own sentence, whole and once
    val named = subject != null || row.labelText.isNotEmpty()
    KitRow(
        title = if (subject != null) stringResource(subject) else row.labelText.ifEmpty { row.summary },
        titleLines = if (named) 0 else KIT_WHOLE,
        supporting = kitFacts(row.labelText.takeIf { subject != null }, row.summary.takeIf { named }, updated.takeIf { needed }),
        end = when {
            needed -> KitEnd.Chip(stringResource(R.string.disclosures_to_read), KitTone.Caution)
            updated != null -> KitEnd.Chip(updated)
            else -> KitEnd.Go()
        },
        selected = selected,
        onClick = onOpen,
    )
}

/** One disclosure whole, and its acknowledgment under it. */
@Composable
internal fun DisclosurePane(detail: DisclosureDetail, noticeId: String, actions: DisclosuresActions) {
    val network = detail.groupId == Sdk.SidecarDisclosureGroupNetwork
    var confirming by remember(detail.key, detail.version) { mutableStateOf(false) }
    val acknowledge = stringResource(if (network) R.string.network_disclosures_ack else R.string.bot_run_understand)
    val offered = detail.canAcknowledge || detail.acknowledging
    val words = disclosureWords(detail.text)
    val notice = disclosureNotice(noticeId)
    val standing = disclosureStanding(detail)
    val asked = rememberKitAskedPage(remember(detail.text) { detail.text.asked })
    KitScreen(
        // the bar has one line, and a sentence stands whole under it
        title = disclosureSubject(detail.text.id)?.let { stringResource(it) } ?: detail.text.labelText.ifEmpty { stringResource(R.string.disclosures_title) },
        onBack = actions::closeDetail,
        foot = if (!offered) null else {
            {
                KitButton(
                    KitAction(acknowledge, enabled = detail.canAcknowledge && asked.read) {
                        if (network) confirming = true else actions.acknowledge(detail)
                    },
                    KitWeight.Primary,
                    fill = true,
                    busy = detail.acknowledging,
                )
            }
        },
    ) {
        KitAskedPage(asked, asks = offered) {
            notice?.let { note(it, key = "notice") }
            if (standing.isNotEmpty()) group("standing") { KitFacts(standing) }
            disclosure(detail.text, words)
        }
    }
    if (confirming) {
        KitConfirm(
            title = stringResource(R.string.disclosures_network_confirm),
            body = stringResource(R.string.disclosures_network_effect),
            confirm = KitAction(acknowledge) {
                confirming = false
                actions.acknowledge(detail)
            },
            onDismiss = { confirming = false },
        )
    }
}

@Composable
private fun disclosureStanding(detail: DisclosureDetail): List<KitFact> = buildList {
    disclosureStandingWords(detail.standingId)?.let {
        val tone = if (detail.standingId == Sdk.SidecarDisclosureNeeded) KitTone.Caution else null
        add(KitFact(stringResource(R.string.disclosures_standing), stringResource(it), tone))
    }
    if (detail.acknowledgedAtMillis != 0L) {
        add(KitFact(stringResource(R.string.disclosures_acknowledged_at), pageTime(detail.acknowledgedAtMillis)))
    }
    if (detail.acknowledgedDeviceName.isNotEmpty()) add(KitFact(stringResource(R.string.device), detail.acknowledgedDeviceName))
}

/** Null for a service that asks for no acknowledgment. */
@StringRes
private fun disclosureStandingWords(standingId: String): Int? = when (standingId) {
    Sdk.SidecarDisclosureAsksNothing -> null
    Sdk.SidecarDisclosureAcknowledged -> R.string.disclosures_acknowledged
    Sdk.SidecarDisclosureEarlier -> R.string.settings_disclosure_previous
    Sdk.SidecarDisclosureNeeded -> R.string.settings_disclosure_unacknowledged
    else -> R.string.disclosures_standing_unknown
}

@Composable
private fun disclosureNotice(noticeId: String): String? = when (noticeId) {
    Sdk.SidecarDisclosuresNoticeNone -> null
    Sdk.SidecarDisclosuresNoticeChanged -> stringResource(R.string.disclosures_changed)
    Sdk.SidecarDisclosuresNoticeRefused -> stringResource(R.string.disclosures_refused)
    else -> stringResource(R.string.disclosures_check)
}
