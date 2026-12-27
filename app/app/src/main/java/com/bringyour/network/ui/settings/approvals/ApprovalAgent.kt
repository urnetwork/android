package com.bringyour.network.ui.settings.approvals

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.account.team.TeamAgentWay
import com.bringyour.network.ui.account.team.agentLevelWord
import com.bringyour.network.ui.account.team.agentPersonName
import com.bringyour.network.ui.account.team.teamAgentWay
import com.bringyour.network.ui.kit.pageName
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarApprovalAgent

/**
 * A teammate asks to use one of the person's agents (sdk,
 * sidecar_approvals_agent.go), for a time and up to a limit. The answer is yes
 * or no to exactly that. The names and the reason are the teammate's own words.
 */
@Immutable
internal data class ApprovalAgent(
    // "" where the network has none
    val personName: String = "",
    val deviceName: String = "",
    // the name on this device, "" for an agent that it doesn't know
    val agentName: String = "",
    // an Sdk.SidecarAgentLevel*
    val levelId: String = "",
    val limitText: String = "",
    val untilMillis: Long = 0,
    val reason: String = "",
    // what they have now, which an approval ends
    val replaces: Boolean = false,
    val replacesUntilMillis: Long = 0,
    // how the session works on their tasks, null where it is given to look only
    val way: TeamAgentWay? = null,
) {
    /** It gives the agent work, and doesn't just look. */
    val prompts: Boolean get() = levelId == Sdk.SidecarAgentLevelPrompt

    /** This build has words for what it gives and what bounds it. Otherwise the request's own lines say it. */
    val isNamed: Boolean get() = agentLevelWord(levelId) != null && (way == null || way.id.isEmpty() || way.boundId in NAMED_BOUNDS)
}

internal fun approvalAgent(agent: SidecarApprovalAgent) = ApprovalAgent(
    personName = agent.personName,
    deviceName = agent.deviceName,
    agentName = agent.agentName,
    levelId = agent.levelId,
    limitText = agent.limitText,
    untilMillis = agent.untilMillis,
    reason = agent.reason,
    replaces = agent.replaces,
    replacesUntilMillis = agent.replacesUntilMillis,
    way = agent.way?.let(::teamAgentWay),
)

private val NAMED_BOUNDS = setOf(Sdk.SidecarAgentBoundSpend, Sdk.SidecarAgentBoundProgram, Sdk.SidecarAgentBoundTime)

// the request's own lines that the words here say
private val saidByAgent: Set<String> by lazy {
    setOf(
        Sdk.SidecarApprovalFieldTarget, Sdk.SidecarApprovalFieldAccess, Sdk.SidecarApprovalFieldFor, Sdk.SidecarApprovalFieldUntil,
        Sdk.SidecarApprovalFieldReason,
    )
}

/** Who wants to use which agent, as the page's first line; null where a name for it is missing. */
@Composable
internal fun approvalAgentWants(agent: ApprovalAgent): String? {
    if (!agent.isNamed || agent.agentName.isEmpty()) return null
    return stringResource(R.string.agent_access_wants, agentPersonName(agent.personName, agent.deviceName), pageName(agent.agentName))
}

/** The page's lines, with those of the request in words. No other line of it is left out. */
@Composable
internal fun approvalAgentFields(agent: ApprovalAgent, fields: List<ApprovalField>): List<ApprovalField> {
    val level = agentLevelWord(agent.levelId)?.takeIf { agent.isNamed }?.let { stringResource(it) } ?: return fields
    return buildList {
        if (agent.agentName.isNotEmpty()) add(ApprovalField("", agent.agentName, name = stringResource(R.string.agent_access_agent)))
        if (agent.deviceName.isNotEmpty()) add(ApprovalField("", agent.deviceName, name = stringResource(R.string.approval_field_device)))
        add(ApprovalField("", level, name = stringResource(R.string.approval_field_access)))
        // tasks whose cost nobody measures have no amount
        if (agent.prompts && agent.limitText.isNotEmpty()) {
            // another maker's harness works with its own sign-in, not with our models
            val note = if (agent.way?.boundId == Sdk.SidecarAgentBoundProgram) null else stringResource(R.string.agent_access_limit_note_yours)
            add(ApprovalField("", listOfNotNull(agent.limitText, note).joinToString("\n"), name = stringResource(R.string.agent_access_limit)))
        }
        if (agent.untilMillis != 0L) add(ApprovalField("", approvalTime(agent.untilMillis), name = stringResource(R.string.approval_field_until)))
        if (agent.reason.isNotEmpty()) add(ApprovalField(Sdk.SidecarApprovalFieldReason, agent.reason, outside = true))
        addAll(fields.filter { it.labelId !in saidByAgent })
    }
}

/** What the page warns of beside its own: an agent that this device doesn't know by name. */
@Composable
internal fun approvalAgentWarnings(agent: ApprovalAgent): List<ApprovalNote> =
    if (agent.agentName.isEmpty()) listOf(ApprovalNote(stringResource(R.string.agent_access_agent_unknown))) else emptyList()

/** What an approval ends and what it lets them do. */
@Composable
internal fun approvalAgentPromise(agent: ApprovalAgent): List<ApprovalPromise> = listOfNotNull(
    if (agent.replaces) ApprovalPromise(stringResource(R.string.agent_access_replaces_theirs, approvalTime(agent.replacesUntilMillis))) else null,
    if (agent.prompts) approvalAgentBound(agent)?.let { ApprovalPromise(it) } else null,
    if (agent.prompts && agent.way?.boundId in OTHER_SIGN_IN) {
        ApprovalPromise(stringResource(R.string.agent_access_way_program_terms, pageName(agent.way?.harnessName.orEmpty())))
    } else {
        null
    },
    if (agent.prompts) ApprovalPromise(stringResource(R.string.agent_access_cant_yours)) else null,
)

// the tasks go to another maker's harness, with the person's own sign-in there
private val OTHER_SIGN_IN = setOf(Sdk.SidecarAgentBoundProgram, Sdk.SidecarAgentBoundTime)

/** What bounds the tasks of a session of another maker's harness, null for one of ours, whose limit says it. */
@Composable
private fun approvalAgentBound(agent: ApprovalAgent): String? {
    val way = agent.way?.takeIf { it.id.isNotEmpty() } ?: return null
    return when (way.boundId) {
        Sdk.SidecarAgentBoundSpend -> stringResource(R.string.agent_access_bound_spend)
        Sdk.SidecarAgentBoundProgram ->
            stringResource(R.string.agent_access_bound_program, pageName(way.harnessName), way.taskCount, way.taskMinutes)
        Sdk.SidecarAgentBoundTime -> stringResource(R.string.agent_access_bound_time, way.taskCount, way.taskMinutes)
        else -> null
    }
}
