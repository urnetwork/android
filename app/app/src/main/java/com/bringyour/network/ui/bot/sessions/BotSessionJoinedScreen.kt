package com.bringyour.network.ui.bot.sessions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import com.bringyour.network.R
import com.bringyour.network.ui.bot.BotComposer
import com.bringyour.network.ui.bot.run.BotConversation
import com.bringyour.network.ui.bot.run.BotThreadLinks
import com.bringyour.network.ui.bot.run.BotThreadRowContent
import com.bringyour.network.ui.bot.run.BotToNewest
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.rememberKitWindowState
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary

/**
 * A session another device runs, watched from here and prompted (T9's Join):
 * T1's conversation under a bar that names the device and leaves it. The
 * session goes on there. Only ordinary prompts go in: the shared terminal and
 * its commands are the bot's own session's (T1).
 */
@Composable
internal fun BotSessionJoinedScreen(joined: BotSessionJoined, actions: BotSessionsActions) {
    BackHandler(onBack = actions::leaveJoined)
    val live = joined.state == "live"
    val ended = stringResource(R.string.bot_agents_live_unavailable)
    val state = rememberKitWindowState()
    // the joined session tells its messages alone, which open nothing here
    val links = remember(joined.deviceName) { object : BotThreadLinks { override val device = joined.deviceName } }
    // how watching works is said until a prompt has gone or the person reads back
    var known by rememberSaveable(joined.key) { mutableStateOf(false) }
    BotConversation(
        head = {
            BotSessionJoinedBar(joined, actions::leaveJoined)
            // where a run of this device has its plan's progress (T26)
            if (live) KitNote(if (joined.deviceName.isEmpty()) stringResource(R.string.bot_work_on_other_device) else stringResource(R.string.bot_work_on_device, pageName(joined.deviceName)))
        },
        foot = {
            if (live && !known && joined.sentCount <= 0) KitNote(stringResource(R.string.bot_sessions_join_scope))
            if (live) BotSessionPrompt(joined, actions)
        },
    ) {
        KitWindowList(
            window = joined.window,
            failed = ended,
            onOlder = actions::loadOlderJoined,
            onNewer = actions::loadNewerJoined,
            state = state,
            onFollowing = { atNewest ->
                if (!atNewest) known = true
                actions.setAtNewestJoined(atNewest)
            },
            onCard = false,
            head = {
                if (!live) {
                    read(
                        KitShown(if (joined.state == "ended") KitBody.Unavailable else KitBody.Skeleton),
                        KitReadWords(empty = "", failed = ended),
                        onRetry = {},
                    ) {}
                }
            },
        ) { row -> BotThreadRowContent(row, joined.texts[row.key]?.string.orEmpty(), links) { null } }
        BotToNewest(state) { actions.setAtNewestJoined(true) }
    }
}

@Composable
private fun BotSessionJoinedBar(joined: BotSessionJoined, onLeave: () -> Unit) {
    val device = joined.deviceName.ifEmpty { stringResource(R.string.bot_sessions_another_device) }
    Row(Modifier.heightIn(min = KitSpace.row), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                botSessionName(joined.label, joined.key),
                Modifier.semantics { heading() },
                style = KitType.body, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(stringResource(R.string.bot_sessions_join_holder, device), style = KitType.detail, color = TextMuted)
        }
        KitButton(KitAction(stringResource(R.string.bot_sessions_leave), onClick = onLeave), KitWeight.Text)
    }
}

// the draft goes once its prompt arrived, and stays where it didn't
@Composable
private fun BotSessionPrompt(joined: BotSessionJoined, actions: BotSessionsActions) {
    var draft by rememberSaveable(joined.key, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var cleared by rememberSaveable(joined.key) { mutableLongStateOf(joined.sentCount) }
    var sent by rememberSaveable(joined.key) { mutableStateOf("") }
    LaunchedEffect(joined.sentCount) {
        if (cleared < joined.sentCount) {
            cleared = joined.sentCount
            if (draft.text == sent) {
                draft = TextFieldValue()
            }
        }
    }
    val canSend = draft.text.isNotBlank() && !joined.sending
    BotComposer(
        value = draft,
        onChange = { draft = it },
        placeholder = stringResource(R.string.bot_run_reply_to, botSessionName(joined.label, joined.key)),
        canSend = canSend,
        sending = joined.sending,
        onSend = {
            if (canSend) {
                sent = draft.text
                actions.sendToJoined(draft.text)
            }
        },
    )
}
