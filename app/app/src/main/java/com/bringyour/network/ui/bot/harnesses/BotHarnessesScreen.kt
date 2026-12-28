package com.bringyour.network.ui.bot.harnesses

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.bot.programs.InstalledSkills
import com.bringyour.network.ui.bot.programs.SkillsUi
import com.bringyour.network.ui.bot.programs.skillsUi
import com.bringyour.network.ui.bot.sessions.BotRemoteSessionRoute
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitCount
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageHostAction
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageStale
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.sdk.Sdk

/**
 * T2 (DESIGN-UI T2) over [viewModel]: this device's harness, the member's
 * other devices and the enclaves this one admitted, with the agents at work
 * there, the skills brought in, and Create remote harness (T3).
 */
@Composable
internal fun BotHarnessesPage(
    viewModel: BotHarnessesViewModel,
    onSkills: () -> Unit,
    onImport: (name: String) -> Unit,
    onSession: (BotRemoteSessionRoute) -> Unit,
    onBack: () -> Unit,
    // null where no machine can be bought (T3)
    onCreate: (() -> Unit)?,
    // the harness whose agents show first, "" for none
    open: String = "",
) {
    val ui = viewModel.sidecar.shown()
    val host by viewModel.host.collectAsStateWithLifecycle()
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val holder = viewModel.sidecar.holder
    LaunchedEffect(holder) { if (query.text.isNotEmpty()) viewModel.actions.search("", query.text) }
    BotHarnessesFrame(
        ui = ui,
        host = host.takeIf { ui == null },
        query = query,
        actions = viewModel.actions,
        onQuery = {
            query = it
            viewModel.actions.search(ui?.filter.orEmpty(), it.text)
        },
        onBack = onBack,
        onCreate = onCreate,
        onSkills = onSkills,
        imports = skillsUi(),
        onImport = onImport,
        onSession = onSession,
        open = open,
    )
}

/** T2 drawn from state alone. */
@Composable
internal fun BotHarnessesFrame(
    ui: BotHarnessesUi?,
    host: SidecarHostState?,
    query: TextFieldValue,
    actions: BotHarnessesActions,
    onQuery: (TextFieldValue) -> Unit,
    onBack: () -> Unit,
    onCreate: (() -> Unit)?,
    onSkills: (() -> Unit)? = null,
    imports: SkillsUi? = null,
    onImport: (name: String) -> Unit = {},
    onSession: (BotRemoteSessionRoute) -> Unit = {},
    open: String = "",
) {
    val failed = stringResource(R.string.remote_harnesses_failed)
    val refused = stringResource(R.string.remote_harnesses_refused)
    val hostWords = host?.let { stringResource(sidecarStateWords(it).lineId) }
    val words = KitReadWords(
        empty = stringResource(R.string.remote_harnesses_none),
        failed = failed,
        unavailable = hostWords ?: if (ui?.errorId == "refused") refused else failed,
        notAllowed = refused,
        stale = ui?.let { pageStale(it.shown, it.updatedAtMillis) },
        unavailableAction = host?.let { pageHostAction(it) },
    )
    val shown = if (host != null) pageReadOf(host).shown else ui?.shown ?: KitShown(KitBody.Skeleton)
    val devices = stringResource(R.string.remote_harnesses_devices)
    val join = stringResource(R.string.remote_harnesses_join_hint)
    val denied = harnessDeniedWords(ui?.devicesDeniedBy.orEmpty())
    val noMatch = stringResource(R.string.bot_harnesses_no_match)
    val searchLabel = stringResource(R.string.bot_harnesses_search)
    val counts = listOf(
        KitCount("working", stringResource(R.string.bot_harnesses_working), ui?.workingCount ?: 0, KitTone.Info),
        KitCount("ready", stringResource(R.string.bot_harnesses_ready), ui?.readyCount ?: 0, KitTone.Good),
        KitCount("away", stringResource(R.string.remote_harnesses_state_not_answering), ui?.awayCount ?: 0),
    )
    val count = if (ui == null) 0 else ui.deviceCount + ui.enclaveCount
    // the harness whose agents are open, "" for none
    var openKey by rememberSaveable { mutableStateOf(open) }
    KitScreen(
        title = stringResource(R.string.bot_harnesses_title),
        onBack = onBack,
        overflow = if (host == null && onSkills != null) {
            listOf(KitAction(stringResource(R.string.skills_featured), onClick = onSkills))
        } else {
            emptyList()
        },
        primary = onCreate?.let { KitAction(stringResource(R.string.bot_harnesses_create), onClick = it) },
    ) {
        KitWindowList(
            window = ui?.window.takeIf { host == null } ?: KitWindow(emptyList(), KitNewest.First),
            failed = failed,
            onOlder = actions::loadOlder,
            onNewer = actions::loadNewer,
            onFollowing = actions::setAtNewest,
            head = {
                if (host == null) {
                    group("here") {
                        BotHarnessHereRow(ui?.here)
                        if (ui != null) BotHarnessKeyRow(ui, actions)
                    }
                    if (imports != null && imports.imports.isNotEmpty()) block("skills") { InstalledSkills(imports, onImport) }
                    title(devices)
                    // in words, never as an empty list
                    if (denied != null) note(denied)
                }
                if (ui != null && shown.body == KitBody.Content) {
                    if (SMALL_COUNT < count) {
                        block("search") { KitSearch(query, onQuery, searchLabel) }
                        counts(counts, setOf(ui.filter)) { actions.search(if (it == ui.filter) "" else it, query.text) }
                    }
                    if (ui.noMatch) block("no-match") { KitMessage(noMatch) }
                    if (0 < ui.workingCount && denied == null) note(join)
                }
                if (denied == null || shown.body != KitBody.Empty) read(shown, words, onRetry = actions::retry, inCard = host == null) {}
            },
        ) { row -> BotHarnessRow(row) { openKey = row.key } }
    }
    ui?.window?.rows?.firstOrNull { it.key == openKey }?.let { row ->
        KitSheet(title = botHarnessName(row), onDismiss = { openKey = "" }) {
            BotHarnessAgents(row) { agent ->
                openKey = ""
                onSession(BotRemoteSessionRoute(row.key, agent.id, agent.runId, row.name, agent.name))
            }
        }
    }
    ui?.key?.takeIf { it.state == "review" || it.state == "sending" }?.let { BotHarnessKeySheet(it, actions) }
}

// the design's small size: a list of this many has no search and no filters
private const val SMALL_COUNT = 12

@Composable
private fun BotHarnessHereRow(here: BotHarnessHere?) {
    KitRow(
        title = stringResource(R.string.bot_run_this_device),
        supporting = here?.takeIf { it.status != "not_open" }?.let { harnessSessions(it.sessionCount, it.status) },
        end = when (here?.status) {
            null -> KitEnd.None
            "working" -> KitEnd.Status(KitDot.Working, stringResource(R.string.bot_harnesses_working))
            "ready" -> KitEnd.Status(KitDot.Good, stringResource(R.string.bot_harnesses_ready))
            else -> KitEnd.Status(KitDot.Offline, stringResource(R.string.bot_harnesses_not_ready))
        },
        leading = { Icon(Icons.Outlined.Computer, contentDescription = null, tint = TextMuted) },
    )
}

/** One harness: its name, how many sessions are there and how it stands. A tap opens the sessions. */
@Composable
private fun BotHarnessRow(row: BotHarnessItem, onOpen: () -> Unit) {
    val count = row.agents.size
    KitRow(
        title = botHarnessName(row),
        pill = tierPill(row.tierId),
        supporting = when {
            row.deniedBy.isNotEmpty() -> harnessDeniedWords(row.deniedBy)
            row.tierOff -> stringResource(R.string.model_tiers_enclave_off)
            else -> harnessSessions(count, row.status)
        },
        end = when (row.status) {
            "working" -> KitEnd.Status(KitDot.Working, stringResource(R.string.bot_harnesses_working))
            "ready" -> KitEnd.Status(KitDot.Good, stringResource(R.string.remote_harnesses_state_reachable))
            "denied" -> KitEnd.Status(KitDot.Offline, stringResource(R.string.bot_run_denied))
            "not_answering" -> KitEnd.Status(KitDot.Offline, stringResource(R.string.remote_harnesses_state_not_answering))
            "stopped" -> KitEnd.Status(KitDot.Idle, stringResource(R.string.bot_harnesses_not_ready))
            else -> KitEnd.Status(KitDot.Idle, stringResource(R.string.remote_harnesses_state_unknown))
        },
        onClick = if (count == 0) null else onOpen,
        leading = {
            Icon(if (row.enclave) Icons.Outlined.Memory else Icons.Outlined.Computer, contentDescription = null, tint = TextMuted)
        },
    )
}

/** How many sessions are in a harness. That there are none is said only of one that answers, for any other it isn't known. */
@Composable
internal fun harnessSessions(count: Int, statusId: String): String? = when {
    0 < count -> pluralStringResource(R.plurals.bot_harnesses_sessions, count, count)
    statusId == "ready" || statusId == "working" -> stringResource(R.string.bot_harnesses_no_sessions)
    else -> null
}

/**
 * Why another device can't be opened from here, an Sdk.SidecarHarnessDeniedBy*
 * value. Null for a reason that says nothing more than its state does.
 */
@Composable
internal fun harnessDeniedWords(id: String): String? = when (id) {
    Sdk.SidecarHarnessDeniedByFeature -> stringResource(R.string.bot_harnesses_denied_feature)
    Sdk.SidecarHarnessDeniedByPolicy -> stringResource(R.string.bot_harnesses_denied_policy)
    else -> null
}

@Composable
private fun botHarnessName(row: BotHarnessItem): String = row.name.ifEmpty { stringResource(R.string.remote_harnesses_unnamed) }

/** What runs on one harness, each agent the way to its session. The agents' names and models are other people's and models' text. */
@Composable
internal fun ColumnScope.BotHarnessAgents(row: BotHarnessItem, onOpen: (BotHarnessAgent) -> Unit = {}) {
    KitGroup {
        row.agents.forEach { agent ->
            KitRow(
                title = agent.name.ifEmpty { agent.id },
                supporting = kitFacts(
                    agent.model,
                    if (agent.agentCount < 2) null else pluralStringResource(R.plurals.bot_harnesses_agents, agent.agentCount, agent.agentCount),
                ),
                end = when (agent.status) {
                    "working" -> KitEnd.Status(KitDot.Working, stringResource(R.string.bot_agent_status_working))
                    "waiting" -> KitEnd.Status(KitDot.Waiting, stringResource(R.string.bot_agent_status_waiting))
                    "blocked" -> KitEnd.Status(KitDot.Caution, stringResource(R.string.bot_agent_status_blocked))
                    "offline" -> KitEnd.Status(KitDot.Offline, stringResource(R.string.bot_agent_status_offline))
                    else -> KitEnd.Status(KitDot.Idle, stringResource(R.string.bot_agent_status_idle))
                },
                onClick = { onOpen(agent) },
            )
        }
    }
}

/** This device's key for outgoing connections. Listing the devices never registers it: that is a review of its own. */
@Composable
private fun BotHarnessKeyRow(ui: BotHarnessesUi, actions: BotHarnessesActions) {
    val key = ui.key
    KitRow(
        title = stringResource(R.string.bot_harnesses_key_review),
        supporting = when (key.state) {
            "registered" -> stringResource(R.string.bot_harnesses_key_registered)
            "failed" -> stringResource(R.string.bot_harnesses_key_failed)
            else -> null
        },
        end = if (key.state == "reading" || key.state == "sending") KitEnd.Busy(stringResource(R.string.loading)) else KitEnd.Go(),
        enabled = ui.here != null && ui.here.status != "not_open",
        onClick = actions::reviewKey,
    )
}

/** What is registered, whole, before the person agrees to exactly it. */
@Composable
private fun BotHarnessKeySheet(key: BotHarnessKey, actions: BotHarnessesActions) {
    val sending = key.state == "sending"
    val decline = { actions.decideKey(key.review, false) }
    val asked = rememberKitAsked(key.networkId + "\n" + key.deviceId + "\n" + key.fingerprint)
    KitSheet(
        title = stringResource(R.string.bot_harnesses_key_confirm),
        onDismiss = { if (!sending) decline() },
        asked = asked,
        foot = {
            KitButtonPair(
                secondary = {
                    KitButton(KitAction(stringResource(R.string.cancel), enabled = !sending, onClick = decline), KitWeight.Secondary, fill = true)
                },
                primary = {
                    KitButton(
                        KitAction(stringResource(R.string.bot_harnesses_key_confirm), enabled = asked.read) { actions.decideKey(key.review, true) },
                        KitWeight.Primary,
                        fill = true,
                        busy = sending,
                    )
                },
            )
        },
    ) {
        KitGroup {
            KitFacts(
                listOf(
                    KitFact(stringResource(R.string.network), key.networkId),
                    KitFact(stringResource(R.string.device), key.deviceId),
                    KitFact(stringResource(R.string.bot_harnesses_key_fingerprint), key.fingerprint),
                ),
            )
        }
        KitNote(stringResource(R.string.bot_harnesses_key_scope))
    }
}
