package com.bringyour.network.ui.bot.sessions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary

/**
 * A session another device runs, watched from here and prompted (T9's Join).
 * Leaving it leaves the session, which goes on there. Only ordinary prompts
 * go in: the shared terminal and its commands are the bot's own session's (T1).
 */
@Composable
internal fun BotSessionJoinedScreen(joined: BotSessionJoined, actions: BotSessionsActions) {
    BackHandler(onBack = actions::leaveJoined)
    val live = joined.state == "live"
    val holder = stringResource(
        R.string.bot_sessions_join_holder,
        joined.deviceName.ifEmpty { stringResource(R.string.bot_sessions_another_device) },
    )
    val scope = stringResource(R.string.bot_sessions_join_scope)
    val agent = if (joined.label.isEmpty()) botSessionName("", joined.key) else stringResource(R.string.bot_sessions_agent, joined.label)
    val you = stringResource(R.string.bot_agents_you)
    val ended = stringResource(R.string.bot_agents_live_unavailable)
    KitScreen(
        title = botSessionName(joined.label, joined.key),
        onBack = actions::leaveJoined,
        foot = if (live) ({ BotSessionPrompt(joined, actions) }) else null,
    ) {
        KitWindowList(
            window = joined.window,
            failed = ended,
            onOlder = actions::loadOlderJoined,
            onNewer = actions::loadNewerJoined,
            onFollowing = actions::setAtNewestJoined,
            onCard = false,
            head = {
                note(holder)
                when {
                    live -> note(scope)
                    else -> read(
                        KitShown(if (joined.state == "ended") KitBody.Unavailable else KitBody.Skeleton),
                        KitReadWords(empty = "", failed = ended),
                        onRetry = {},
                    ) {}
                }
            },
        ) { message ->
            Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                Text(if (message.person) you else agent, style = KitType.detail, color = TextMuted)
                SelectionContainer { Text(joined.texts[message.key]?.string.orEmpty(), style = KitType.body, color = TextPrimary) }
            }
        }
    }
}

// the draft goes once its prompt arrived, and stays where it didn't
@Composable
private fun BotSessionPrompt(joined: BotSessionJoined, actions: BotSessionsActions) {
    var draft by rememberSaveable(joined.key, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var cleared by rememberSaveable(joined.key) { mutableLongStateOf(joined.sentCount) }
    LaunchedEffect(joined.sentCount) {
        if (cleared < joined.sentCount) {
            cleared = joined.sentCount
            draft = TextFieldValue()
        }
    }
    val send = { if (draft.text.isNotBlank() && !joined.sending) actions.sendToJoined(draft.text) }
    Row(verticalAlignment = Alignment.Bottom) {
        URTextInput(
            value = draft,
            onValueChange = { draft = it },
            onSend = send,
            placeholder = stringResource(R.string.bot_run_placeholder),
            label = null,
            enabled = !joined.sending,
            maxLines = 6,
            modifier = Modifier.weight(1f),
        )
        KitButton(
            KitAction(stringResource(R.string.send), enabled = draft.text.isNotBlank(), onClick = send),
            KitWeight.Text,
            busy = joined.sending,
        )
    }
}
