package com.bringyour.network.ui.bot.run

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageWritten
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.SidecarRunRequestService

/** What an agent asks the person to connect. */
@Immutable
internal data class AskedService(
    // as the connected services take them, [featureIds] the way it came
    val serviceId: String,
    val featureIds: String,
    val name: String,
    // the person's connection that the agent wants more of, "" for a new one
    val connection: String = "",
    // what the agent wants it for
    val features: List<String> = emptyList(),
    // the agent's own words
    val reason: String = "",
    // the run has read text that others wrote
    val tainted: Boolean = false,
)

internal fun SidecarRunRequestService.toUi() = AskedService(
    serviceId, featureIds, serviceName, connection,
    features?.let { list -> sdkValues(list.len(), list::get) { it.words.ifEmpty { it.id } } }.orEmpty(),
    agentReason, tainted,
)

/**
 * An agent needs a service that the person hasn't connected, or more of one that they have. Nothing is agreed to here:
 * [onConnect] opens the connected services with what it asks for chosen, and the person's sign-in there answers it.
 */
@Composable
internal fun BotRunConnect(asked: AskedService, notNow: KitAction, onConnect: () -> Unit) = KitAttention(
    title = if (asked.connection.isEmpty()) {
        stringResource(R.string.bot_run_connect_title, pageName(asked.name))
    } else {
        stringResource(R.string.bot_run_connect_more, pageName(asked.connection))
    },
    actions = listOf(KitAction(stringResource(if (asked.connection.isEmpty()) R.string.connect else R.string.add), onClick = onConnect), notNow),
    body = if (asked.tainted) stringResource(R.string.private_outside) else null,
    request = asked.toString(),
    details = {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            if (asked.features.isNotEmpty()) {
                KitSectionTitle(stringResource(R.string.connections_features))
                asked.features.forEach { KitText(pageWritten(it), KitType.body, TextPrimary) }
            }
            if (asked.reason.isNotEmpty()) {
                KitSectionTitle(stringResource(R.string.approval_field_agent_reason))
                KitCode(asked.reason, words = true)
            }
        }
    },
)
