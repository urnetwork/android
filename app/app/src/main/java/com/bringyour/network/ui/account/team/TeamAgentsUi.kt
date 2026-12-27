package com.bringyour.network.ui.account.team

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamAgent
import com.bringyour.sdk.SidecarTeamAgentAccess
import com.bringyour.sdk.SidecarTeamAgentAnswer
import com.bringyour.sdk.SidecarTeamAgentAsk
import com.bringyour.sdk.SidecarTeamAgentEnd
import com.bringyour.sdk.SidecarTeamAgentNotice
import com.bringyour.sdk.SidecarTeamAgentPage
import com.bringyour.sdk.SidecarTeamAgentUse
import com.bringyour.sdk.SidecarTeamAgentsSnapshot
import com.bringyour.sdk.SidecarTeamAgentsViewController
import com.bringyour.sdk.SidecarTeamAgentWaitingAnswer
import com.bringyour.sdk.SidecarTeamAgentWay

/**
 * The sessions that the Team's people show each other, using one of a
 * teammate's, and who may use one of the person's own (sdk,
 * sidecar_team_agents_view_controller.go, which calls a session an agent). One
 * is shared whole, with its helpers, and never its harness or its device. What
 * may be asked, given, sent and paid is decided there. Names, reasons, tasks
 * and answers are other people's words, or their agents'.
 */
@Immutable
internal data class TeamAgentsUi(
    val read: PageRead,
    val agents: List<TeamAgent> = emptyList(),
    val hasMore: Boolean = false,
    val showSearch: Boolean = false,
    val query: String = "",
    // nothing is like what was searched
    val noMatch: Boolean = false,
    // the Team's rules don't let anybody ask yet, and whether this person may change them
    val rulesClosed: Boolean = false,
    val canChangeRules: Boolean = false,
    // the sheet that asks, null while it is closed
    val ask: TeamAgentAsk? = null,
    // the teammate's agent that is open, null for none
    val use: TeamAgentUse? = null,
    // the person's own agent whose page is open, null for none
    val page: TeamAgentPage? = null,
    // the question before an access ends, somebody's or the person's own
    val end: TeamAgentEnd? = null,
    // what came of the last act, until it was read
    val notice: TeamAgentNotice? = null,
)

@Immutable
internal data class TeamAgent(
    val key: String,
    val name: String,
    // the harness on a device that it belongs to: those of one stand together under its name
    val groupKey: String = "",
    val harnessName: String = "",
    // whose it is and where it runs, "" where the network has no name of it
    val personName: String = "",
    val deviceName: String = "",
    // an Sdk.SidecarTeamAgent*
    val stateId: String = Sdk.SidecarTeamAgentNone,
    // an Sdk.SidecarAgentLevel*
    val levelId: String = "",
    val untilMillis: Long = 0,
    val limitText: String = "",
    // an Sdk.SidecarAgentWork*, "" for one that the person has no access to
    val workId: String = "",
    val answerUntilMillis: Long = 0,
    val canAsk: Boolean = false,
    val closed: Boolean = false,
    val canOpen: Boolean = false,
    val canTakeBack: Boolean = false,
    val isTakingBack: Boolean = false,
    // its session is of another maker's harness
    val otherHarness: Boolean = false,
)

/** The sheet that asks. [id] is this opening's own, which each of its calls names. */
@Immutable
internal data class TeamAgentAsk(
    val id: Long,
    // null once it isn't shown any more
    val agent: TeamAgent?,
    // an Sdk.SidecarTeamStep*
    val stateId: String = Sdk.SidecarTeamStepEdit,
    val levelIds: List<String> = emptyList(),
    val levelId: String = "",
    val hourChoices: List<Long> = emptyList(),
    val hours: Long = 0,
    // whole dollars, none where the level spends nothing
    val limitChoices: List<Long> = emptyList(),
    val limitUsd: Long = 0,
    val reason: String = "",
    val reasonTooLong: Boolean = false,
    val canSend: Boolean = false,
    // a yes takes the place of what they have, which ends then
    val replaces: Boolean = false,
    val replacesUntilMillis: Long = 0,
    // an Sdk.SidecarTeamAgentError*, "" for none
    val errorId: String = "",
) {
    val sending: Boolean get() = stateId == Sdk.SidecarTeamStepSending
}

/** A teammate's agent that the person may use. [id] is this opening's own. */
@Immutable
internal data class TeamAgentUse(
    val id: Long,
    val agent: TeamAgent,
    // an Sdk.SidecarAgentUse*
    val stateId: String,
    val canSend: Boolean = false,
    val canStop: Boolean = false,
    val isSending: Boolean = false,
    val isStopping: Boolean = false,
    // the tasks that the agent has taken since this opened
    val sentCount: Long = 0,
    // why it did nothing more for this person, an Sdk.SidecarAgentHeld*
    val heldId: String = "",
    // of the newest task, null before the first
    val answer: TeamAgentAnswer? = null,
    // how its device works on the tasks, null until it said so
    val way: TeamAgentWay? = null,
)

/** How a teammate's tasks are worked on in a session, and what bounds them. */
@Immutable
internal data class TeamAgentWay(
    // an Sdk.SidecarAgentWay*, "" for a session of our own harness
    val id: String,
    // an Sdk.SidecarAgentBound*
    val boundId: String = "",
    val taskCount: Long = 0,
    val taskMinutes: Long = 0,
    val harnessName: String = "",
)

internal fun teamAgentWay(way: SidecarTeamAgentWay) = TeamAgentWay(way.id, way.boundId, way.taskCount, way.taskMinutes, way.harnessName)

/** What became of the newest task's answer. [text] is a teammate's agent's: text alone, never a link or a command. */
@Immutable
internal data class TeamAgentAnswer(
    // an Sdk.SidecarAgentAnswer*
    val stateId: String,
    val text: String = "",
)

/** Whether the Team sees one of the person's own agents, who may use it, and the answers that wait to go out. */
@Immutable
internal data class TeamAgentPage(
    val agentId: String,
    val harnessName: String = "",
    // an Sdk.SidecarRead*
    val readId: String,
    // this device decides about it; else [answeredOnName] does
    val canManage: Boolean = false,
    val answeredOnName: String = "",
    val shown: Boolean = false,
    val canShow: Boolean = false,
    // why the Team can't be shown it, an Sdk.SidecarAgentShow*, "" for no reason to say
    val showReasonId: String = "",
    val isChanging: Boolean = false,
    val access: List<TeamAgentAccess> = emptyList(),
    val answers: List<TeamAgentWaitingAnswer> = emptyList(),
)

@Immutable
internal data class TeamAgentAccess(
    val key: String,
    val personName: String,
    val deviceName: String = "",
    val levelId: String = "",
    val untilMillis: Long = 0,
    val spentText: String = "",
    val limitText: String = "",
    // an Sdk.SidecarAgentBound*, and the tasks that count toward it
    val boundId: String = "",
    val taskUsedCount: Long = 0,
    val taskCount: Long = 0,
    // the agent works for them now
    val isWorking: Boolean = false,
    val isEnding: Boolean = false,
)

/** An answer that a teammate gets once its agent's person sends it, and not before. [text] is to the letter what goes out. */
@Immutable
internal data class TeamAgentWaitingAnswer(
    val id: String,
    val agentName: String,
    val personName: String = "",
    val taskText: String = "",
    val text: String = "",
    val untilMillis: Long = 0,
    val canSend: Boolean = false,
    val isSending: Boolean = false,
    // Don't send is on its way
    val isKeeping: Boolean = false,
    // an Sdk.SidecarAgentBlocked*, "" for none
    val blockedId: String = "",
)

@Immutable
internal data class TeamAgentEnd(
    val id: Long,
    val personName: String = "",
    val deviceName: String = "",
    // the person gives up what a teammate gave them
    val isOwnAccess: Boolean = false,
)

/** What came of an act: [errorId] "" where it was done. */
@Immutable
internal data class TeamAgentNotice(
    // an Sdk.SidecarTeamAgentAct*
    val actId: String,
    val errorId: String = "",
    val personName: String = "",
    val answeredOnName: String = "",
)

internal fun teamAgentsController(controller: SidecarTeamAgentsViewController) =
    object : KitController<SidecarTeamAgentsSnapshot, TeamAgentsUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarTeamAgentsSnapshot? = controller.snapshot
        override fun version(snapshot: SidecarTeamAgentsSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarTeamAgentsSnapshot, previous: TeamAgentsUi?) = TeamAgentsUi(
            read = snapshot.read.toPage(),
            agents = sdkValues(snapshot.agents.len(), snapshot.agents::get, ::teamAgent),
            hasMore = snapshot.moreAgents,
            showSearch = snapshot.sizeId == Sdk.SidecarSizeMedium || snapshot.sizeId == Sdk.SidecarSizeLarge,
            query = snapshot.query,
            noMatch = snapshot.matchCount == 0L && snapshot.query.isNotBlank(),
            rulesClosed = snapshot.rulesId == Sdk.SidecarTeamAgentRulesClosed,
            canChangeRules = snapshot.canChangeRules,
            ask = snapshot.ask?.let(::teamAgentAsk),
            use = snapshot.use?.let(::teamAgentUse),
            page = snapshot.page?.let(::teamAgentPage),
            end = snapshot.end?.let(::teamAgentEnd),
            notice = snapshot.notice?.let(::teamAgentNotice),
        )
    }

private fun teamAgent(agent: SidecarTeamAgent) = TeamAgent(
    key = agent.key,
    name = agent.name,
    groupKey = agent.groupKey,
    harnessName = agent.harnessName,
    personName = agent.personName,
    deviceName = agent.deviceName,
    stateId = agent.stateId,
    levelId = agent.levelId,
    untilMillis = agent.untilMillis,
    limitText = agent.limitText,
    workId = agent.workId,
    answerUntilMillis = agent.answerUntilMillis,
    canAsk = agent.canAsk,
    closed = agent.closed,
    canOpen = agent.canOpen,
    canTakeBack = agent.canTakeBack,
    isTakingBack = agent.isTakingBack,
    otherHarness = agent.otherHarness,
)

private fun teamAgentAsk(ask: SidecarTeamAgentAsk) = TeamAgentAsk(
    id = ask.id,
    agent = ask.agent?.let(::teamAgent),
    stateId = ask.stateId,
    levelIds = sdkValues(ask.levelIds.len(), ask.levelIds::get) { it },
    levelId = ask.levelId,
    hourChoices = List(ask.hourChoices.len().toInt()) { ask.hourChoices.get(it.toLong()) },
    hours = ask.hours,
    limitChoices = List(ask.limitChoices.len().toInt()) { ask.limitChoices.get(it.toLong()) },
    limitUsd = ask.limitUsd,
    reason = ask.reason,
    reasonTooLong = ask.reasonTooLong,
    canSend = ask.canSend,
    replaces = ask.replaces,
    replacesUntilMillis = ask.replacesUntilMillis,
    errorId = ask.errorId,
)

private fun teamAgentUse(use: SidecarTeamAgentUse) = TeamAgentUse(
    id = use.id,
    agent = teamAgent(use.agent),
    stateId = use.stateId,
    canSend = use.canSend,
    canStop = use.canStop,
    isSending = use.isSending,
    isStopping = use.isStopping,
    sentCount = use.sentCount,
    heldId = use.heldId,
    answer = use.answer?.let(::teamAgentAnswer),
    way = use.way?.let(::teamAgentWay),
)

private fun teamAgentAnswer(answer: SidecarTeamAgentAnswer) = TeamAgentAnswer(answer.stateId, answer.text)

private fun teamAgentPage(page: SidecarTeamAgentPage) = TeamAgentPage(
    agentId = page.agentId,
    harnessName = page.harnessName,
    readId = page.readId,
    canManage = page.canManage,
    answeredOnName = page.answeredOnName,
    shown = page.shown,
    canShow = page.canShow,
    showReasonId = page.showReasonId,
    isChanging = page.isChanging,
    access = sdkValues(page.access.len(), page.access::get, ::teamAgentAccess),
    answers = sdkValues(page.answers.len(), page.answers::get, ::teamAgentWaitingAnswer),
)

private fun teamAgentAccess(access: SidecarTeamAgentAccess) = TeamAgentAccess(
    key = access.key,
    personName = access.personName,
    deviceName = access.deviceName,
    levelId = access.levelId,
    untilMillis = access.untilMillis,
    spentText = access.spentText,
    limitText = access.limitText,
    boundId = access.boundId,
    taskUsedCount = access.taskUsedCount,
    taskCount = access.taskCount,
    isWorking = access.isWorking,
    isEnding = access.isEnding,
)

private fun teamAgentWaitingAnswer(answer: SidecarTeamAgentWaitingAnswer) = TeamAgentWaitingAnswer(
    id = answer.id,
    agentName = answer.agentName,
    personName = answer.personName,
    taskText = answer.taskText,
    text = answer.text,
    untilMillis = answer.untilMillis,
    canSend = answer.canSend,
    isSending = answer.isSending,
    isKeeping = answer.isKeeping,
    blockedId = answer.blockedId,
)

private fun teamAgentEnd(end: SidecarTeamAgentEnd) = TeamAgentEnd(end.id, end.personName, end.deviceName, end.isOwnAccess)

private fun teamAgentNotice(notice: SidecarTeamAgentNotice) =
    TeamAgentNotice(notice.actId, notice.errorId, notice.personName, notice.answeredOnName)

/** What somebody may do with an agent; null for a level that this build has no words for. */
@StringRes
internal fun agentLevelWord(levelId: String): Int? = when (levelId) {
    Sdk.SidecarAgentLevelLook -> R.string.agent_access_look
    Sdk.SidecarAgentLevelPrompt -> R.string.agent_access_prompt
    else -> null
}

/** "Claude Code on Ben's laptop", with what of it has a name; null where neither has. */
@Composable
internal fun agentPlace(harnessName: String, deviceName: String): String? = when {
    harnessName.isEmpty() -> deviceName.ifEmpty { null }?.let { pageName(it) }
    deviceName.isEmpty() -> pageName(harnessName)
    else -> stringResource(R.string.agent_access_on_device, pageName(harnessName), pageName(deviceName))
}

/** Why an act did nothing, or that nobody knows yet whether it did. The rest are the repositories', but for one that names a repository. */
@Composable
internal fun agentAccessError(errorId: String, answeredOnName: String): String = when (errorId) {
    Sdk.SidecarTeamAgentErrorRules -> stringResource(R.string.agent_access_rules_closed)
    Sdk.SidecarTeamAgentErrorBusy -> stringResource(R.string.agent_access_error_busy)
    Sdk.SidecarTeamAgentErrorLevel -> stringResource(R.string.agent_access_error_level)
    Sdk.SidecarTeamProjectErrorClosed -> stringResource(R.string.repo_access_error_gone)
    else -> repoAccessError(errorId, answeredOnName)
}

/** What came of the last act; null for one that the page shows itself, or that this build doesn't know. */
@Composable
internal fun agentAccessNotice(notice: TeamAgentNotice): String? = when {
    notice.errorId.isNotEmpty() -> agentAccessError(notice.errorId, notice.answeredOnName)
    notice.actId == Sdk.SidecarTeamAgentActAsk -> stringResource(R.string.repo_access_asked)
    notice.actId == Sdk.SidecarTeamAgentActTakeBack -> stringResource(R.string.repo_access_taken_back)
    notice.actId == Sdk.SidecarTeamAgentActShow -> stringResource(R.string.agent_access_shown)
    notice.actId == Sdk.SidecarTeamAgentActHide -> stringResource(R.string.agent_access_hidden)
    notice.actId == Sdk.SidecarTeamAgentActEnd -> stringResource(R.string.agent_access_end_done, agentPersonName(notice.personName))
    notice.actId == Sdk.SidecarTeamAgentActGiveUp -> stringResource(R.string.agent_access_given_up)
    notice.actId == Sdk.SidecarTeamAgentActAnswerSend -> stringResource(R.string.agent_access_answer_sent_done, agentPersonName(notice.personName))
    notice.actId == Sdk.SidecarTeamAgentActAnswerKeep -> stringResource(R.string.agent_access_answer_kept)
    else -> null
}

/** Whose session it is or who uses it, inside a sentence: their address, else their device, else that it is a teammate. */
@Composable
internal fun agentPersonName(personName: String, deviceName: String = ""): String = when {
    personName.isNotEmpty() -> pageAddress(personName)
    deviceName.isNotEmpty() -> pageName(deviceName)
    else -> stringResource(R.string.agent_access_teammate)
}
