package com.bringyour.network.ui.bot.tuning

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.programs.FormField
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitCodeText
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.support.supportRefusal
import com.bringyour.sdk.Sdk

/** How many lines of the file one row of the page holds: the file has a line for every run. */
private const val FILE_LINES = 24

/**
 * Sends a result to support, with everything that is sent over the button:
 * the message, and the file, whose rest opens in place to its last character. A model's name that isn't
 * in URnetwork's list may be the person's own word, so it stands by itself and
 * goes along only as they say so. The label and the address of their own
 * provider are never in the file.
 */
@Composable
internal fun TuningSendPage(
    ui: ModelTuningUi,
    send: TuningSendUi,
    actions: ModelTuningActions,
    openSupport: (() -> Unit)?,
    host: SidecarHostState,
    named: Boolean,
) {
    val title = stringResource(R.string.tuning_send_title)
    val message = stringResource(R.string.tuning_send_message)
    val all = stringResource(R.string.tuning_send_all)
    val line = stringResource(R.string.tuning_send_line)
    val words = pageWords(send.read, host, empty = "", failed = stringResource(R.string.tuning_send_unread))
    val chunks = remember(send.fileText) { fileChunks(send.fileText) }
    var whole by rememberSaveable(send.tuningId) { mutableStateOf(false) }
    KitColumn {
        if (named) title(title, "send")
        note(line, "line")
        if (send.asksNotice || send.refusalId.isNotEmpty() || send.refusalDetail.isNotEmpty() || ui.failedAct == Sdk.SidecarTuningActSend) {
            block("refused") { SendRefusal(ui, send, actions, openSupport) }
        }
        read(send.read.shown, words, { actions.openSend(send.tuningId) }) {
            if (send.ownName.isNotEmpty()) {
                group("name") {
                    KitRow(
                        stringResource(R.string.tuning_send_name),
                        supporting = untrusted(send.ownName),
                        end = KitEnd.Switch(send.withName, actions::setWithName),
                    )
                }
                block("name-line") { KitNote(stringResource(R.string.tuning_send_name_line)) }
            }
            block("message") {
                // emptied, the field stays so: the first message goes then, as it says below
                var emptied by remember(send.tuningId) { mutableStateOf(false) }
                FormField(
                    message,
                    if (emptied) send.text else send.text.ifEmpty { send.message },
                    {
                        if (it.isEmpty()) emptied = true
                        actions.setText(it)
                    },
                    maxLines = 6,
                )
            }
            title(all, "all")
            // the message as it goes, also while the field is empty
            block("sent-message") { KitCode(send.text.ifBlank { send.message }, words = true) }
            note(send.fileName, "file-name")
            rows(if (whole) chunks.indices.toList() else chunks.indices.take(1), { "file:$it" }) { index ->
                SelectionContainer { KitCodeText(chunks[index], Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.xs)) }
            }
            if (!whole && 1 < chunks.size) {
                group("whole") { KitRow(stringResource(R.string.bot_agents_show_all), onClick = { whole = true }) }
            }
            block("send-button") {
                KitButton(
                    KitAction(stringResource(R.string.send), enabled = send.canSend) { actions.send(send.digest) },
                    KitWeight.Primary, fill = true, busy = ui.act == Sdk.SidecarTuningActSend,
                )
            }
        }
    }
    if (send.asksSecret) {
        KitConfirm(
            title = stringResource(R.string.support_secret_title),
            body = stringResource(R.string.support_secret_text),
            confirm = KitAction(stringResource(R.string.support_send_anyway), danger = true) { actions.sendAnyway(send.digest) },
            // the same words again take the question away
            onDismiss = { actions.setText(send.text) },
        )
    }
}

/** Why it wasn't sent: support's notice that waits to be read, support's own answer, or a failure. */
@Composable
private fun SendRefusal(ui: ModelTuningUi, send: TuningSendUi, actions: ModelTuningActions, openSupport: (() -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        if (send.asksNotice) {
            KitMessage(
                stringResource(R.string.tuning_send_notice),
                action = openSupport?.let { KitAction(stringResource(R.string.support_read_more), onClick = it) },
                inCard = true,
            )
        }
        val context = LocalContext.current
        val refused = supportRefusal(send.refusalId)?.let { stringResource(it) } ?: send.refusalDetail.ifEmpty { null }
        if (refused != null) {
            KitMessage(
                kitFacts(
                    refused,
                    if (send.retryAtMillis != 0L) {
                        stringResource(R.string.support_retry_at, DateFormat.getTimeFormat(context).format(send.retryAtMillis))
                    } else {
                        null
                    },
                ).orEmpty(),
                inCard = true,
            )
        } else if (ui.failedAct == Sdk.SidecarTuningActSend) {
            KitMessage(tuningFailedWords(ui), action = KitAction(stringResource(R.string.got_it), onClick = actions::clearFailed), inCard = true)
        }
    }
}

/** The file in pieces of whole lines that joined with a line break are the file again. */
internal fun fileChunks(text: String): List<String> =
    if (text.isEmpty()) emptyList() else text.split('\n').chunked(FILE_LINES) { it.joinToString("\n") }
