package com.bringyour.network.ui.bot.programs

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAskedPage
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTabText
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.rememberKitAskedPage
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.kit.text
import com.bringyour.network.ui.kit.tint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** What the export and the share page ask their controller for. */
internal interface ArchiveActions {
    fun refresh() = Unit
    fun forGoal(on: Boolean) = Unit
    fun goal(text: String) = Unit
    fun allowHistory(on: Boolean) = Unit
    fun reviewEditor() = Unit
    fun acceptEditor(reviewVersion: Long, key: String, accepted: Boolean) = Unit
    fun propose(reviewVersion: Long) = Unit
    fun edit(proposalVersion: Long, agent: String, instructions: String) = Unit
    fun acceptPlan(proposalVersion: Long, agent: String, accepted: Boolean) = Unit
    fun acceptProposal(proposalVersion: Long) = Unit
    fun discardProposal(proposalVersion: Long) = Unit
    fun citation(proposalVersion: Long, key: String, included: Boolean) = Unit
    fun history(on: Boolean) = Unit
    fun audience(id: String) = Unit
    fun description(text: String) = Unit
    fun binary(reviewVersion: Long, key: String, included: Boolean) = Unit
    fun review() = Unit

    // picks the place, writes the file and moves it there
    fun export(reviewVersion: Long) = Unit

    // picks another place for the file that was written
    fun placeAgain() = Unit
    fun share(reviewVersion: Long) = Unit
    fun shareLink(link: String) = Unit
    fun back() = Unit
}

/**
 * T15 and T16 in their frame, drawn from state alone. Each step replaces the
 * one before it on the same page. [away] is the host's state while there is no
 * controller to choose anything with: the page says that, and offers nothing.
 */
@Composable
internal fun ArchiveFrame(ui: ArchiveUi, sharing: Boolean, actions: ArchiveActions, onBack: () -> Unit, away: SidecarHostState? = null) {
    if (away != null) return AwayFrame(stringResource(if (sharing) R.string.share else R.string.programs_export), away, onBack)
    val title = stringResource(if (sharing) R.string.share else R.string.programs_export)
    val text = archiveText()
    var edited by rememberSaveable { mutableStateOf("") }
    var discarding by rememberSaveable { mutableStateOf(false) }
    val proposal = ui.proposal
    val contents = ui.contents
    // a proposal is accepted for all that it says, and what the person sets on it changes none of that
    val asked = proposal?.takeIf { ui.step == ArchiveStep.Proposal }?.let { rememberKitAskedPage(remember(it) { it.asked }) }
    KitScreen(
        title = title,
        onBack = if (ui.leaves) onBack else actions::back,
        foot = { ArchiveFoot(ui, title, sharing, actions, read = asked?.read == true, onDiscard = { discarding = true }, onDone = onBack) },
    ) {
        val blocks: KitColumnScope.() -> Unit = {
            when (ui.step) {
                ArchiveStep.Choices -> {
                    choices(ui, sharing, text, actions)
                    if (contents != null) contents(ui, contents, sharing, text, actions)
                }
                ArchiveStep.Editor -> ui.editorTerms?.let { editor(ui, it, actions) }
                ArchiveStep.Proposal -> proposal?.let { proposal(ui, it, text, actions) { agent -> edited = agent } }
                ArchiveStep.Contents -> contents?.let { contents(ui, it, sharing, text, actions) }
            }
            if (sharing) linkNotice(ui.linkFor, text)
        }
        if (asked == null) KitColumn(content = blocks) else KitAskedPage(asked, asks = proposal?.accepted == false, content = blocks)
    }
    val agent = proposal?.agents?.firstOrNull { it.name == edited && !it.leftOut }
    if (proposal != null && agent != null && !proposal.accepted) {
        InstructionsSheet(agent, onDone = { edited = "" }) { actions.edit(proposal.version, agent.name, it) }
    }
    if (discarding && proposal != null) {
        KitConfirm(
            title = stringResource(R.string.programs_discard_title),
            body = stringResource(R.string.programs_discard_body),
            confirm = KitAction(stringResource(R.string.programs_discard), danger = true) {
                discarding = false
                actions.discardProposal(proposal.version)
            },
            onDismiss = { discarding = false },
        )
    }
}

private val Proposal.asked: String
    get() = copy(version = 0, canAccept = false, accepted = false, citations = emptyList(), agents = agents.map { it.copy(planAccepted = false) }).toString()

// who sees what of a link, from its review to the link itself
private fun KitColumnScope.linkNotice(linkFor: LinkFor, text: ArchiveText) {
    when (linkFor) {
        LinkFor.Unsaid -> Unit
        LinkFor.Members -> note(text.membersNotice, key = "notice")
        LinkFor.AnyAccount -> {
            note(text.accountsNotice, key = "notice")
            note(text.accountsRead, key = "read")
        }
    }
}

/** The page's words, read before its column is laid out. */
private class ArchiveText(
    val membersNotice: String,
    val accountsNotice: String,
    val accountsRead: String,
    val accountsHistory: String,
    val audience: String,
    val untrusted: String,
    val agents: String,
    val removed: String,
    val binary: String,
    val history: String,
    val servers: String,
    val approval: String,
)

@Composable
private fun archiveText() = ArchiveText(
    membersNotice = stringResource(R.string.programs_link_warning),
    accountsNotice = stringResource(R.string.programs_link_warning_accounts),
    accountsRead = stringResource(R.string.programs_share_accounts_notice),
    accountsHistory = stringResource(R.string.programs_share_accounts_history),
    audience = stringResource(R.string.programs_audience),
    untrusted = stringResource(R.string.bot_run_untrusted_text),
    agents = stringResource(R.string.bot_agents_title),
    removed = stringResource(R.string.programs_removed),
    binary = stringResource(R.string.programs_unread_files),
    history = stringResource(R.string.epoch_history),
    servers = stringResource(R.string.programs_served_by),
    approval = stringResource(R.string.programs_approval_says),
)

/** The one action of each step, with why the last one stopped over it. */
@Composable
private fun ArchiveFoot(
    ui: ArchiveUi,
    act: String,
    sharing: Boolean,
    actions: ArchiveActions,
    read: Boolean,
    onDiscard: () -> Unit,
    onDone: () -> Unit,
) {
    val proposal = ui.proposal
    when {
        !sharing && ui.review.stageId == Sdk.SidecarReviewStageDone && ui.place != ArchivePlace.Placed -> {
            val failed = ui.place == ArchivePlace.Failed
            if (failed) KitNote(stringResource(R.string.burner_file_save_failed), Modifier.padding(bottom = KitSpace.s))
            KitButton(
                KitAction(stringResource(if (failed) R.string.retry else R.string.done), onClick = actions::placeAgain),
                KitWeight.Primary,
                fill = true,
                busy = !failed,
            )
        }
        ui.review.stageId == Sdk.SidecarReviewStageDone -> {
            if (!sharing) KitNote(stringResource(R.string.programs_saved_file, bytes(ui.writtenByteCount)), Modifier.padding(bottom = KitSpace.s))
            KitButton(KitAction(stringResource(R.string.done), onClick = onDone), KitWeight.Primary, fill = true)
        }
        ui.contents == null && proposal != null && !proposal.accepted -> {
            reviewProblemWords(ui.proposalProblemId)?.let { KitNote(it, Modifier.padding(bottom = KitSpace.s)) }
            KitButtonPair(
                secondary = {
                    KitButton(KitAction(stringResource(R.string.programs_discard), enabled = !ui.deciding, onClick = onDiscard), KitWeight.Secondary, fill = true)
                },
                primary = {
                    KitButton(
                        KitAction(stringResource(R.string.programs_accept), enabled = proposal.canAccept && read) { actions.acceptProposal(proposal.version) },
                        KitWeight.Primary,
                        fill = true,
                        busy = ui.deciding,
                    )
                },
            )
        }
        ui.contents == null && proposal == null && ui.forGoal ->
            ReviewFoot(ui.editor, stringResource(R.string.programs_propose), actions::reviewEditor, actions::propose)
        sharing -> {
            // no link before the page has said whom it is for
            val review = if (ui.linkFor == LinkFor.Unsaid) ui.review.copy(canAct = false) else ui.review
            ReviewFoot(review, act, actions::review, actions::share)
        }
        else -> ReviewFoot(ui.review, act, actions::review, actions::export)
    }
}

// what to take: all of it, or a smaller one a model makes for a goal
private fun KitColumnScope.choices(ui: ArchiveUi, sharing: Boolean, text: ArchiveText, actions: ArchiveActions) {
    block("which") {
        KitChoice(
            options = listOf(
                KitOption(false, stringResource(R.string.programs_whole), if (ui.history) null else stringResource(R.string.programs_manifest)),
                KitOption(true, stringResource(R.string.programs_smaller), stringResource(R.string.programs_smaller_line)),
            ),
            selected = ui.forGoal,
            onSelect = actions::forGoal,
        )
    }
    if (ui.forGoal) {
        block("goal") { FormField(stringResource(R.string.programs_goal), ui.goal, actions::goal) }
        group("editor-history") {
            KitRow(title = stringResource(R.string.programs_allow_history), end = KitEnd.Switch(ui.allowHistory, actions::allowHistory))
        }
    } else {
        if (sharing) audience(ui, text, actions)
        if (ui.takesDescription) {
            block("description") {
                FormField(
                    stringResource(R.string.programs_share_description),
                    ui.description,
                    actions::description,
                    note = if (0 < ui.descriptionOverCount) stringResource(R.string.bot_agents_too_long) else null,
                    maxLines = 6,
                )
            }
        }
        group("history") {
            KitRow(
                title = stringResource(R.string.programs_include_history),
                supporting = if (ui.linkFor == LinkFor.AnyAccount) text.accountsHistory else null,
                end = KitEnd.Switch(ui.history, actions::history),
            )
        }
    }
}

// what the model that makes the smaller one is sent, and what its provider sees, before it is asked
private fun KitColumnScope.editor(ui: ArchiveUi, terms: EditorTerms, actions: ArchiveActions) {
    group("editor") {
        KitRow(title = stringResource(R.string.programs_goal), supporting = untrusted(terms.goal))
        KitRow(title = stringResource(R.string.bot_run_models_title), end = KitEnd.Value(untrusted(terms.model)))
        KitRow(
            title = stringResource(R.string.programs_allow_history),
            end = KitEnd.Value(stringResource(if (terms.allowHistory) R.string.on else R.string.off)),
        )
    }
    reviewAsks(ui.editor, actions::refresh, actions::acceptEditor)
}

private fun KitColumnScope.proposal(ui: ArchiveUi, proposal: Proposal, text: ArchiveText, actions: ArchiveActions, onEdit: (String) -> Unit) {
    if (proposal.untrusted) note(text.untrusted, key = "untrusted")
    group("proposal") {
        KitRow(title = untrusted(proposal.name), titleLines = KIT_WHOLE, supporting = kitFacts(untrusted(proposal.description), untrusted(proposal.goal), untrusted(proposal.model)))
    }
    title(text.agents)
    for (agent in proposal.agents) {
        group("agent:" + agent.name) {
            val edges = proposal.edges.filter { it.from == agent.name }
            KitRow(
                title = untrusted(agent.name),
                titleLines = KIT_WHOLE,
                supporting = kitFacts(
                    untrusted(agent.role),
                    untrusted(agent.model),
                    untrusted(agent.profile),
                    *edges.map { edge ->
                        stringResource(if (edge.launches) R.string.programs_node_launches else R.string.programs_node_messages, untrusted(edge.to))
                    }.toTypedArray(),
                    hiddenWords(agent.hiddenCount),
                ),
                end = when {
                    agent.leftOut -> KitEnd.Value(stringResource(R.string.programs_left_out))
                    proposal.accepted || ui.deciding -> KitEnd.None
                    else -> KitEnd.Act(KitAction(stringResource(R.string.programs_edit)) { onEdit(agent.name) })
                },
            )
            // what changed, or all of it for an agent whose words are new
            if (agent.diff != null) DiffText(agent.diff) else if (!agent.leftOut) InstructionsText(agent.instructions)
            if (agent.needsPlan) {
                SentenceRow(
                    stringResource(R.string.programs_choose_plan_model, untrusted(agent.model), untrusted(agent.name), untrusted(proposal.name)),
                )
                KitRow(
                    title = stringResource(R.string.programs_accept),
                    end = KitEnd.Switch(agent.planAccepted, onChange = { actions.acceptPlan(proposal.version, agent.name, it) }, busy = ui.deciding && !proposal.accepted),
                    enabled = !proposal.accepted,
                )
            }
        }
    }
    // the history the model named goes only when it is chosen, once the program is accepted
    if (proposal.accepted && proposal.citations.isNotEmpty()) {
        title(text.history)
        rows(proposal.citations, key = { "citation:" + it.key }) { citation ->
            KitRow(
                title = untrusted(citation.agent),
                titleLines = KIT_WHOLE,
                supporting = citation.key.take(12),
                end = KitEnd.Switch(citation.included) { actions.citation(proposal.version, citation.key, it) },
            )
        }
    }
}

@Composable
private fun hiddenWords(count: Int): String? = if (count == 0) null else pluralStringResource(R.plurals.programs_hidden_characters, count, count)

/** Another's words whole: they are what a model will be told. */
@Composable
internal fun InstructionsText(text: String) {
    KitText(untrusted(text), KitType.detail, TextPrimary, Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.m))
}

/** Lines taken out and put in, each with its sign beside its colour, and how many the same were left out between. */
@Composable
internal fun DiffText(
    lines: List<DiffLine>,
    // what each side is called for a screen reader
    added: String = stringResource(R.string.programs_diff_added),
    removed: String = stringResource(R.string.programs_diff_removed),
) {
    Column(Modifier.fillMaxWidth().padding(bottom = KitSpace.m).horizontalScroll(rememberScrollState())) {
        lines.forEach { line ->
            val (sign, tone, word) = when (line.kindId) {
                Sdk.SidecarDiffAdded -> Triple("+ ", KitTone.Good, added)
                Sdk.SidecarDiffRemoved -> Triple("− ", KitTone.Danger, removed)
                else -> Triple("  ", null, null)
            }
            val shown = if (line.kindId == Sdk.SidecarDiffFold) {
                pluralStringResource(R.plurals.programs_diff_same, line.count, line.count)
            } else {
                sign + untrusted(line.text)
            }
            KitTabText(
                AnnotatedString(shown),
                style = KitType.code,
                color = when {
                    tone != null -> tone.text
                    line.kindId == Sdk.SidecarDiffFold -> TextMuted
                    else -> TextPrimary
                },
                modifier = Modifier
                    .then(if (tone == null) Modifier else Modifier.background(tone.tint))
                    .fillMaxWidth()
                    .padding(horizontal = KitSpace.edge)
                    .then(if (word == null) Modifier else Modifier.semantics { stateDescription = word }),
            )
        }
    }
}

// all of what leaves, before it does; after, the link to it
private fun KitColumnScope.contents(ui: ArchiveUi, contents: ArchiveContents, sharing: Boolean, text: ArchiveText, actions: ArchiveActions) {
    reviewPending(ui.review)
    if (sharing && ui.review.stageId == Sdk.SidecarReviewStageDone) {
        group("link") {
            val copy = rememberKitCopy()
            val label = stringResource(R.string.vless_copy_link)
            KitRow(title = label, supporting = contents.link, onClick = { copy(label, contents.link, false) })
            KitRow(title = stringResource(R.string.share), end = KitEnd.Go(), onClick = { actions.shareLink(contents.link) })
        }
    }
    if (sharing && ui.step == ArchiveStep.Contents) audience(ui, text, actions)
    group("what") {
        KitRow(title = untrusted(contents.name), titleLines = KIT_WHOLE, supporting = kitFacts(untrusted(contents.description), untrusted(contents.goal)))
        contents.counts.forEach { (kind, count) -> KitRow(title = countWord(kind), end = KitEnd.Value(LocalConfiguration.current.locales[0].count(count))) }
        // the switch above says it while it can still change
        if (ui.step == ArchiveStep.Contents) KitRow(title = text.history, end = KitEnd.Value(stringResource(if (contents.history) R.string.on else R.string.off)))
        if (contents.byteCount != 0L) KitRow(title = stringResource(R.string.programs_size), end = KitEnd.Value(bytes(contents.byteCount)))
    }
    if (contents.agents.isNotEmpty()) {
        title(text.agents)
        rows(contents.agents, key = { "agent:" + it.first }) { (name, model) -> KitRow(title = untrusted(name), titleLines = KIT_WHOLE, end = KitEnd.Value(untrusted(model))) }
    }
    if (contents.removedCount != 0L) {
        title(text.removed)
        rows(contents.removed, key = { "removed:" + it.first }) { (rule, count) ->
            KitRow(title = untrusted(rule), titleLines = KIT_WHOLE, end = KitEnd.Value(LocalConfiguration.current.locales[0].count(count)))
        }
    }
    if (contents.binary.isNotEmpty()) {
        title(text.binary)
        rows(contents.binary, key = { "binary:" + it.key }) { file ->
            KitRow(
                title = kitFacts(untrusted(file.type), bytes(file.byteCount)).orEmpty(),
                supporting = file.key.take(12),
                end = KitEnd.Switch(file.included, onChange = { actions.binary(ui.review.version, file.key, it) }, busy = ui.review.acting || ui.review.reviewing),
            )
        }
    }
    if (contents.servers.isNotEmpty()) {
        title(text.servers)
        rows(contents.servers, key = { "server:" + it.key }) { server ->
            KitRow(
                title = untrusted(server.name).ifEmpty { server.key.take(12) },
                titleLines = KIT_WHOLE,
                supporting = if (server.enclave) stringResource(R.string.programs_place_enclave) else null,
            )
        }
    }
    if (contents.lines.isNotEmpty()) {
        title(text.approval)
        rows(contents.lines.distinct(), key = { "line:$it" }) { SentenceRow(untrusted(it)) }
    }
}

// who the link is for, the choice of it while there is one, and whether anything will answer it
private fun KitColumnScope.audience(ui: ArchiveUi, text: ArchiveText, actions: ArchiveActions) {
    if (ui.picksAudience) {
        title(text.audience)
        block("audience") {
            KitChoice(options = ui.audienceIds.map { KitOption(it, audienceWord(it).orEmpty()) }, selected = ui.audienceId, onSelect = actions::audience)
            audienceWarning(ui.contents)?.let { KitNote(it, Modifier.padding(top = KitSpace.s)) }
        }
    } else if (ui.linkFor != LinkFor.Unsaid) {
        group("audience") {
            KitRow(title = text.audience, supporting = kitFacts(audienceWord(ui.contents?.audienceId), audienceWarning(ui.contents)))
        }
    }
}

/** Whom a program's link is for, in words; null while nothing says it that this version knows. */
@Composable
internal fun audienceWord(audienceId: String?): String? = when (linkFor(audienceId)) {
    LinkFor.Unsaid -> null
    LinkFor.Members -> stringResource(R.string.your_network)
    LinkFor.AnyAccount -> stringResource(R.string.bridge_visitor_accounts)
}

/** Why a share's link may not answer: an Sdk.SidecarShare* warning in words, null for none. */
@Composable
internal fun shareWarningWord(warningId: String): String? = when (warningId) {
    "" -> null
    Sdk.SidecarShareNoneAlwaysOn -> stringResource(R.string.programs_share_not_always)
    Sdk.SidecarShareNone -> stringResource(R.string.programs_share_none)
    else -> stringResource(R.string.programs_share_unproved)
}

@Composable
private fun audienceWarning(contents: ArchiveContents?): String? = contents?.let {
    kitFacts(shareWarningWord(it.warningId), if (it.untilIndexer) stringResource(R.string.programs_share_until_indexer) else null)
}

/** What the core counted; a kind this version has no word for keeps the core's own. */
@Composable
private fun countWord(kindId: String): String = when (kindId) {
    "agents" -> stringResource(R.string.bot_agents_title)
    "edges" -> stringResource(R.string.connections)
    "inputs" -> stringResource(R.string.programs_inputs)
    "sessions" -> stringResource(R.string.bot_sessions_title)
    "messages" -> stringResource(R.string.programs_count_messages)
    "untrusted" -> stringResource(R.string.programs_count_untrusted)
    "files" -> stringResource(R.string.templates_new_files)
    "binary files" -> stringResource(R.string.programs_unread_files)
    "omitted" -> stringResource(R.string.programs_count_omitted)
    "private runs" -> stringResource(R.string.programs_count_private)
    "outside mail" -> stringResource(R.string.programs_count_mail)
    "calendar events" -> stringResource(R.string.programs_count_calendar)
    "fetched pages" -> stringResource(R.string.programs_count_pages)
    "file reads" -> stringResource(R.string.programs_count_reads)
    "web searches" -> stringResource(R.string.programs_count_searches)
    "connected services" -> stringResource(R.string.settings_connected_services)
    else -> untrusted(kindId)
}

/** "47 KB", as the system writes a size. */
@Composable
internal fun bytes(count: Long): String = Formatter.formatShortFileSize(LocalContext.current, count)

/** One agent's instructions, changed whole. The proposal then comes back from the core as another. */
@Composable
private fun InstructionsSheet(agent: ProposalAgent, onDone: () -> Unit, onSave: (String) -> Unit) {
    var typed by rememberSaveable(agent.name) { mutableStateOf(agent.instructions) }
    KitSheet(
        title = untrusted(agent.name),
        onDismiss = onDone,
        foot = {
            KitButton(
                KitAction(stringResource(R.string.save), enabled = typed != agent.instructions) {
                    onSave(typed)
                    onDone()
                },
                KitWeight.Primary,
                fill = true,
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            FormField(stringResource(R.string.agent_prefs_instructions), typed, { typed = it }, maxLines = 12)
        }
    }
}
