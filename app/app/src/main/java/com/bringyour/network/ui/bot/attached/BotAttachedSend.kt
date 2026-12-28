package com.bringyour.network.ui.bot.attached

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.bot.tiers.TiersOverAct
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts

/**
 * What a task needs before it goes to an open session: which one, where
 * several have the model (T20), and once the page of who can read the work.
 * One that needs neither goes with no sheet, and one that couldn't be sent
 * says why.
 */
@Composable
internal fun BotAttachedSendSheet(send: BotAttachedSend?, actions: BotAttachedActions) {
    // reading and sending are the composer's to show
    if (send == null || send.step == "reading" || send.step == "sending") return
    if (send.needsTiers) {
        TiersOverAct(onNotNow = actions::cancelSend)
        return
    }
    KitSheet(
        title = botAttachedSendTitle(send),
        onDismiss = actions::cancelSend,
        foot = { BotAttachedSendFoot(send, actions) },
    ) { BotAttachedSendContent(send, actions) }
}

@Composable
private fun botAttachedSendTitle(send: BotAttachedSend): String {
    val title = stringResource(R.string.attached_title)
    return when {
        // more than are listed: the search finds the others
        send.hasMore -> stringResource(R.string.bot_sessions_group_count, title, send.sessionCount)
        else -> title
    }
}

// the sheet scrolls what is in it
@Composable
private fun BotAttachedSendContent(send: BotAttachedSend, actions: BotAttachedActions) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        if (send.failedReason.isNotEmpty()) {
            KitNote(stringResource(botAttachedFailureWords(send.failedReason)), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        when (send.step) {
            "choose" -> BotAttachedChoice(send, actions)
            "no_session" -> KitMessage(stringResource(R.string.attached_no_session))
            else -> KitNote(send.task)
        }
        if (send.step == "no_session" && send.harnesses.isNotEmpty()) KitGroup { send.harnesses.forEach { KitRow(title = it) } }
    }
}

@Composable
private fun BotAttachedChoice(send: BotAttachedSend, actions: BotAttachedActions) {
    if (send.canSearch) {
        var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(send.query)) }
        KitSearch(
            query,
            {
                query = it
                actions.searchSessions(it.text)
            },
            stringResource(R.string.bot_sessions_search_action),
        )
    }
    if (send.sessions.isEmpty()) KitMessage(stringResource(R.string.bot_agents_no_match))
    KitGroup {
        send.sessions.forEach { session ->
            KitRow(
                title = kitFacts(session.device, session.project.ifEmpty { session.session }).orEmpty(),
                pill = tierPill(session.tierId),
                supporting = kitFacts(session.harness, session.model, session.effort, session.permission),
                end = if (session.busy) {
                    KitEnd.Status(KitDot.Working, stringResource(R.string.attached_busy))
                } else {
                    KitEnd.Status(KitDot.Idle, stringResource(R.string.bot_agent_status_idle))
                },
                onClick = { actions.chooseSession(send.version, session) },
            )
        }
    }
}

@Composable
private fun BotAttachedSendFoot(send: BotAttachedSend, actions: BotAttachedActions) {
    val primary = when (send.step) {
        "failed" -> KitAction(stringResource(R.string.try_again), enabled = send.canResend) { actions.resend(send.version) }
        else -> null
    }
    val cancel = KitAction(stringResource(R.string.cancel), onClick = actions::cancelSend)
    if (primary == null) {
        KitButton(cancel, KitWeight.Secondary, fill = true)
    } else {
        KitButtonPair(
            secondary = { KitButton(cancel, KitWeight.Secondary, fill = true) },
            primary = { KitButton(primary, KitWeight.Primary, fill = true) },
        )
    }
}
