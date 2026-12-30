package com.bringyour.network.ui.account.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitListSearch
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitFormText
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import java.text.NumberFormat
import java.util.Currency
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What the Team's agents ask for, each a person's own tap. An id names the
 * sheet, page or question that the person sees: a call for an older one does
 * nothing.
 */
internal interface TeamAgentsActions {
    fun refresh() = Unit
    fun more() = Unit
    fun search(text: String) = Unit
    fun startAsk(key: String) = Unit
    fun setLevel(id: Long, levelId: String) = Unit
    fun setHours(id: Long, hours: Long) = Unit
    fun setLimit(id: Long, limitUsd: Long) = Unit
    fun setReason(id: Long, text: String) = Unit
    fun send(id: Long) = Unit
    fun closeAsk() = Unit
    fun takeBack(key: String) = Unit

    /** Opens a teammate's agent that the person may use. */
    fun open(agent: TeamAgent) = Unit

    /** Opens the page of one of the person's own. */
    fun openOwn(agent: TeamAgent) = Unit
    fun sendTask(id: Long, text: String) = Unit
    fun stopTask(id: Long) = Unit
    fun askGiveUp(key: String) = Unit
    fun cancelEnd() = Unit
    fun confirmEnd(id: Long) = Unit
    fun dismissNotice() = Unit
}

/** Account > Team > Shared sessions: what the Team's people show each other, asking to use one, and over it a teammate's agent that this person may use. */
@Composable
internal fun TeamAgentsPage(viewModel: TeamViewModel, place: TeamPlace, onOpenAgent: (name: String) -> Unit, onBack: () -> Unit) {
    val page = viewModel.agents
    val ui = page.shown()
    val actions = remember(viewModel, onOpenAgent) {
        object : TeamAgentsActions {
            private val controller get() = page.controller

            override fun refresh() = controller?.refresh() ?: Unit
            override fun more() = controller?.loadMore() ?: Unit
            override fun search(text: String) = controller?.setQuery(text) ?: Unit
            override fun startAsk(key: String) = controller?.startAsk(key) ?: Unit
            override fun setLevel(id: Long, levelId: String) = controller?.setAskLevel(id, levelId) ?: Unit
            override fun setHours(id: Long, hours: Long) = controller?.setAskHours(id, hours) ?: Unit
            override fun setLimit(id: Long, limitUsd: Long) = controller?.setAskLimit(id, limitUsd) ?: Unit
            override fun setReason(id: Long, text: String) = controller?.setAskReason(id, text) ?: Unit
            override fun send(id: Long) = controller?.sendAsk(id) ?: Unit
            override fun closeAsk() = controller?.closeAsk() ?: Unit
            override fun takeBack(key: String) = controller?.takeBack(key) ?: Unit
            override fun open(agent: TeamAgent) = viewModel.openAgent(agent.key)
            override fun openOwn(agent: TeamAgent) = onOpenAgent(agent.name)
            override fun sendTask(id: Long, text: String) = controller?.sendTask(id, text) ?: Unit
            override fun stopTask(id: Long) = controller?.stopTask(id) ?: Unit
            override fun askGiveUp(key: String) = controller?.askGiveUp(key) ?: Unit
            override fun cancelEnd() = controller?.cancelEnd() ?: Unit
            override fun confirmEnd(id: Long) = controller?.confirmEnd(id) ?: Unit
            override fun dismissNotice() = controller?.dismissNotice() ?: Unit
        }
    }
    // the Team has none of this any more, or the person isn't in it: the row that led here is gone too
    val gone = ui?.read?.shown?.body.let { it == KitBody.Unavailable || it == KitBody.NotAllowed }
    LaunchedEffect(gone) { if (gone) viewModel.leaveAgents() }
    val host = viewModel.hostState.now()
    if (place == TeamPlace.Agent) {
        val key = viewModel.agentKey
        // the controller that opens after a background has none open
        LaunchedEffect(page.holder, key) { openUse(snapshotFlow { page.current }, { page.controller?.openUse(key) }, viewModel::agentGone) }
        TeamAgentUseFrame(ui, host, actions, onBack)
    } else {
        TeamAgentsFrame(ui, host, actions, onBack)
    }
    ui?.ask?.let { TeamAgentAskSheet(it, actions) }
}

/**
 * Opens a teammate's session once the list was read: before that the sdk knows of none, and does nothing.
 * It does nothing either for one that this person can't use any more, which is [gone] then.
 */
internal suspend fun openUse(ui: Flow<TeamAgentsUi?>, open: () -> Unit, gone: () -> Unit) {
    // a list that didn't load says so, and may load yet
    ui.first { it?.read?.shown?.body == KitBody.Content || it?.read?.shown?.body == KitBody.Empty }
    open()
    // the sdk opens it before it asks the session's device. No controller is a background, after which this starts over
    withTimeoutOrNull(OPENS_MILLIS) { ui.first { it == null || it.use != null }.let { true } } ?: gone()
}

private const val OPENS_MILLIS = 5_000L

/** The list in its frame, drawn from state alone. */
@Composable
internal fun TeamAgentsFrame(ui: TeamAgentsUi?, host: SidecarHostState, actions: TeamAgentsActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.agent_access_empty) + "\n" + stringResource(R.string.agent_access_empty_line),
        failed = stringResource(R.string.something_went_wrong),
    )
    val line = stringResource(R.string.agent_access_line)
    val closed = if (ui?.rulesClosed != true) null else {
        stringResource(if (ui.canChangeRules) R.string.agent_access_rules_closed_admin else R.string.agent_access_rules_closed)
    }
    val search = stringResource(R.string.bot_sessions_search_action)
    val noMatch = stringResource(R.string.search_none_found, ui?.query.orEmpty())
    val notice = ui?.notice?.let { agentAccessNotice(it) }
    val places = teamAgentPlaces(ui?.agents.orEmpty())
    KitScreen(title = stringResource(R.string.agent_access_title), onBack = onBack) {
        KitColumn {
            if (notice != null) {
                block("notice") { KitMessage(notice, action = KitAction(stringResource(R.string.dismiss), onClick = actions::dismissNotice), inCard = true) }
            }
            note(line, key = "line")
            if (closed != null) note(closed, key = "closed", tone = KitTone.Caution)
            if (ui?.showSearch == true) block("search") { KitListSearch(ui.query, search, actions::search) }
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 4) {
                if (ui == null) return@read
                if (ui.noMatch) note(noMatch, key = "no-match")
                for (place in places) {
                    val key = place.agents.first().key
                    if (place.name != null) title(place.name, key = "place:$key")
                    if (place.person != null) note(place.person, key = "person:$key")
                    rows(place.agents, { "agent:" + it.key }) { TeamAgentRow(it, actions) }
                }
                more(if (ui.hasMore) KitMore.Ready else KitMore.End, words.failed, onMore = actions::more)
            }
        }
    }
}

/** The sessions of one harness on one device, under its name and whose it is. */
private class TeamAgentPlace(val name: String?, val person: String?, val agents: List<TeamAgent>)

@Composable
private fun teamAgentPlaces(agents: List<TeamAgent>): List<TeamAgentPlace> {
    val groups = remember(agents) {
        val all = mutableListOf<MutableList<TeamAgent>>()
        for (agent in agents) if (all.lastOrNull()?.last()?.groupKey == agent.groupKey) all.last() += agent else all += mutableListOf(agent)
        all
    }
    return groups.map { group ->
        val first = group.first()
        TeamAgentPlace(agentPlace(first.harnessName, first.deviceName), first.personName.ifEmpty { null }?.let { pageAddress(it) }, group)
    }
}

@Composable
private fun TeamAgentRow(agent: TeamAgent, actions: TeamAgentsActions) {
    val ask = stringResource(R.string.agent_access_ask)
    val takeBack = stringResource(R.string.approvals_lasting_take_back)
    val opens = when {
        agent.stateId == Sdk.SidecarTeamAgentOwn -> ({ actions.openOwn(agent) })
        agent.canOpen -> ({ actions.open(agent) })
        else -> null
    }
    KitRow(
        title = pageName(agent.name),
        supporting = agentWorkWord(agent.workId).let { work ->
            // who asked for more has what they had still
            if (!agent.canOpen || agent.stateId == Sdk.SidecarTeamAgentAllowed) kitFacts(work, teamAgentState(agent))
            else listOfNotNull(kitFacts(work, teamAgentAllowed(agent)), teamAgentState(agent)).joinToString("\n")
        },
        end = when {
            agent.isTakingBack -> KitEnd.Busy(takeBack)
            agent.canTakeBack -> KitEnd.Act(KitAction(takeBack) { actions.takeBack(agent.key) })
            opens != null -> KitEnd.Go()
            agent.canAsk -> KitEnd.Act(KitAction(ask) { actions.startAsk(agent.key) })
            else -> KitEnd.None
        },
        onClick = opens,
    )
}

/** What the session does, for those who may see it; null for all others. */
@Composable
internal fun agentWorkWord(workId: String): String? = when (workId) {
    Sdk.SidecarAgentWorkWorks -> stringResource(R.string.agent_access_works)
    Sdk.SidecarAgentWorkWaits -> stringResource(R.string.agent_access_waits)
    Sdk.SidecarAgentWorkAway -> stringResource(R.string.agent_access_away)
    else -> null
}

/** What the person may do with it, until when and up to how much. */
@Composable
internal fun teamAgentAllowed(agent: TeamAgent): String? = kitFacts(
    agentLevelWord(agent.levelId)?.let { stringResource(it) },
    repoAccessUntil(agent.untilMillis, open = null),
    if (agent.levelId != Sdk.SidecarAgentLevelPrompt || agent.limitText.isEmpty()) null else stringResource(R.string.agent_access_up_to, agent.limitText),
)

/** What the agent is to the person; null for one that they have nothing of and may ask for. */
@Composable
internal fun teamAgentState(agent: TeamAgent): String? = when (agent.stateId) {
    Sdk.SidecarTeamAgentNone -> if (agent.closed) stringResource(R.string.repo_access_closed) else null
    Sdk.SidecarTeamAgentWaiting -> stringResource(R.string.repo_access_waiting, pageDate(agent.answerUntilMillis, time = true))
    Sdk.SidecarTeamAgentApproved -> stringResource(R.string.repo_access_approved)
    Sdk.SidecarTeamAgentAllowed -> teamAgentAllowed(agent)
    Sdk.SidecarTeamAgentDenied -> stringResource(R.string.repo_access_denied)
    Sdk.SidecarTeamAgentExpired -> stringResource(R.string.repo_access_expired)
    Sdk.SidecarTeamAgentEnded -> stringResource(R.string.repo_access_ended)
    Sdk.SidecarTeamAgentOwn -> stringResource(R.string.bot_file_yours)
    else -> null
}

@Composable
private fun TeamAgentAskSheet(ask: TeamAgentAsk, actions: TeamAgentsActions) = KitSheet(
    title = teamAgentAskTitle(ask),
    // one that is being sent goes once it was
    onDismiss = actions::closeAsk,
    foot = { TeamAgentAskFoot(ask, actions) },
) { TeamAgentAskContent(ask, actions) }

@Composable
internal fun teamAgentAskTitle(ask: TeamAgentAsk): String = when {
    ask.agent == null -> stringResource(R.string.agent_access_ask)
    ask.agent.personName.isEmpty() -> stringResource(R.string.agent_access_ask_title_unnamed)
    else -> stringResource(R.string.agent_access_ask_title, pageAddress(ask.agent.personName))
}

/** What to ask for: to do what, for how long, up to how much, and why. It gives nothing away, and says what a yes would replace. */
@Composable
internal fun TeamAgentAskContent(ask: TeamAgentAsk, actions: TeamAgentsActions) {
    val enabled = !ask.sending && ask.agent != null
    val reason = rememberKitFormText(ask.reason)
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
        ask.agent?.let { KitText(pageName(it.name), KitType.body, TextPrimary) }
        ask.agent?.personName?.takeIf { it.isNotEmpty() }?.let { KitNote(stringResource(R.string.agent_access_answered_by, pageAddress(it))) }
        val levels = ask.levelIds.mapNotNull { id -> agentLevelWord(id)?.let { KitOption(id, stringResource(it), enabled = ask.agent != null) } }
        if (1 < levels.size) {
            Labeled(stringResource(R.string.approval_field_access)) { KitChoice(levels, ask.levelId, onSelect = { actions.setLevel(ask.id, it) }, busy = ask.sending) }
        } else {
            agentLevelWord(ask.levelId)?.let { level ->
                KitGroup { KitRow(stringResource(R.string.approval_field_access), end = KitEnd.Value(stringResource(level))) }
            }
        }
        val times = ask.hourChoices.mapNotNull { hours -> repoAccessHours(hours)?.let { KitOption(hours, stringResource(it), enabled = ask.agent != null) } }
        Labeled(stringResource(R.string.repo_access_how_long)) { KitChoice(times, ask.hours, onSelect = { actions.setHours(ask.id, it) }, busy = ask.sending) }
        if (ask.limitChoices.isNotEmpty()) {
            Labeled(stringResource(R.string.agent_access_limit), stringResource(R.string.agent_access_limit_note)) {
                KitChoice(ask.limitChoices.map { KitOption(it, dollars(it), enabled = ask.agent != null) }, ask.limitUsd, onSelect = { actions.setLimit(ask.id, it) }, busy = ask.sending)
            }
        }
        URTextInput(
            value = reason.field,
            onValueChange = { next -> reason.type(next) { actions.setReason(ask.id, it) } },
            label = stringResource(R.string.repo_access_reason),
            isValid = !ask.reasonTooLong,
            supportingText = if (ask.reasonTooLong) stringResource(R.string.repo_access_reason_long) else null,
            enabled = enabled,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            maxLines = REASON_LINES,
        )
        if (ask.replaces) {
            KitNote(stringResource(R.string.agent_access_replaces_yours, pageDate(ask.replacesUntilMillis, time = true)), tone = KitTone.Caution)
        }
        if (ask.levelId == Sdk.SidecarAgentLevelPrompt) KitNote(agentCant(ask.agent?.personName.orEmpty(), ask.agent?.deviceName.orEmpty()))
        ask.agent?.let { agentCopied(it) }?.let { KitNote(it) }
    }
}

private const val REASON_LINES = 5

/** That a session of another maker's harness is worked on in a copy, by our own; null for one of ours. */
@Composable
internal fun agentCopied(agent: TeamAgent): String? = if (!agent.isCopied) null else {
    stringResource(R.string.agent_access_copy_theirs, agentPersonName(agent.personName, agent.deviceName), agentHarnessName(agent.harnessName))
}

/** The harness in a sentence, "another program" for one that gave no name of its own. */
@Composable
internal fun agentHarnessName(name: String): String = if (name.isEmpty()) stringResource(R.string.agent_access_other_harness) else pageName(name)

/** What a teammate's agent never does for them, and that its person reads the answer first. A part of the promise, so it is never cut. */
@Composable
internal fun agentCant(personName: String, deviceName: String): String =
    stringResource(R.string.agent_access_cant, agentPersonName(personName, deviceName))

/** Whole dollars as the person's language writes them. */
private fun dollars(usd: Long): String = NumberFormat.getCurrencyInstance().apply {
    currency = Currency.getInstance("USD")
    maximumFractionDigits = 0
}.format(usd)

@Composable
private fun Labeled(label: String, note: String? = null, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
    KitNote(label)
    content()
    if (note != null) KitNote(note)
}

@Composable
internal fun ColumnScope.TeamAgentAskFoot(ask: TeamAgentAsk, actions: TeamAgentsActions) {
    if (ask.errorId.isNotEmpty()) KitMessage(agentAccessError(ask.errorId, answeredOnName = ""), inCard = true)
    KitButtonPair(
        secondary = {
            KitButton(KitAction(stringResource(R.string.cancel), enabled = !ask.sending, onClick = actions::closeAsk), KitWeight.Secondary, fill = true)
        },
        primary = {
            KitButton(
                KitAction(stringResource(R.string.send), enabled = ask.canSend && !ask.sending) { actions.send(ask.id) },
                KitWeight.Primary,
                fill = true,
                busy = ask.sending,
            )
        },
    )
}
