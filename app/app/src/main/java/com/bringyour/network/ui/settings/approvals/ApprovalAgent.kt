package com.bringyour.network.ui.settings.approvals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.account.team.agentLevelWord
import com.bringyour.network.ui.account.team.agentPersonName
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.theme.TextPrimary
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
) {
    /** It gives the agent work, and doesn't just look. */
    val prompts: Boolean get() = levelId == Sdk.SidecarAgentLevelPrompt

    /** This build has words for what it gives. Otherwise the request's own lines say it. */
    val isNamed: Boolean get() = agentLevelWord(levelId) != null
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
)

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
    val level = agentLevelWord(agent.levelId)?.let { stringResource(it) } ?: return fields
    return buildList {
        if (agent.agentName.isNotEmpty()) add(ApprovalField("", agent.agentName, name = stringResource(R.string.agent_access_agent)))
        if (agent.deviceName.isNotEmpty()) add(ApprovalField("", agent.deviceName, name = stringResource(R.string.approval_field_device)))
        add(ApprovalField("", level, name = stringResource(R.string.approval_field_access)))
        if (agent.prompts) {
            val note = stringResource(R.string.agent_access_limit_note_yours)
            add(ApprovalField("", agent.limitText + "\n" + note, name = stringResource(R.string.agent_access_limit)))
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

/** What an approval ends and what it lets them do, directly over Approve, whole. */
@Composable
internal fun ApprovalAgentPromise(agent: ApprovalAgent) {
    if (!agent.replaces && !agent.prompts) return
    Column(Modifier.fillMaxWidth().padding(bottom = KitSpace.s), verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
        if (agent.replaces) {
            KitText(stringResource(R.string.agent_access_replaces_theirs, approvalTime(agent.replacesUntilMillis)), style = KitType.detail, color = TextPrimary)
        }
        if (agent.prompts) KitText(stringResource(R.string.agent_access_cant_yours), style = KitType.detail, color = TextPrimary)
    }
}
