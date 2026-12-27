package com.bringyour.network.ui.bot.files

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.awaitCancellation

/** This view replaces the terminal until the person returns. It is never
 * instanced by a tool call, an incoming event or a search response.
 */
@Composable
internal fun BotFileScreen(ui: BotFileUi, model: BotFileScreenModel, host: BotFileHost) {
    val selection = ui.selection ?: return
    val file = ui.revision
    host.Pickers()
    BackHandler { model.back() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, file?.session) {
        if (file != null) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    awaitCancellation()
                } finally {
                    model.checkpoint()
                }
            }
        }
    }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().imePadding().padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(enabled = !ui.busy, onClick = { model.back() }) {
                    Text(stringResource(R.string.back))
                }
                if (file != null && ui.editable) {
                    Button(enabled = ui.canSave, onClick = { model.save() }) {
                        Text(stringResource(if (ui.waiter.isEmpty()) R.string.save else R.string.bot_file_save_now))
                    }
                }
            }
            if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (ui.failed) {
                Text(stringResource(R.string.dev_log_verbosity_unavailable), color = MaterialTheme.colorScheme.error)
            }
            if (file == null) {
                BotFileResults(ui, selection, model)
            } else {
                Text(file.path, style = MaterialTheme.typography.titleMedium)
                when {
                    ui.conflict != null -> BotFileConflict(ui.conflict, ui.busy, model)
                    else -> {
                        BotFileActions(ui, file, model)
                        BotFileText(ui, model, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Group expanded names by location in order of the best result. Only
 * materialize visible rows. The first five previews retain their ranking.
 */
@Composable
private fun BotFileResults(ui: BotFileUi, selection: BotFileSelection, model: BotFileScreenModel) {
    var words by remember(selection) { mutableStateOf(selection.query) }
    val reply = ui.cards
    var handing by remember(reply) { mutableStateOf<Pair<BotFileCard, Int>?>(null) }
    if (reply?.items?.size != 1 || ui.list) {
        Text(stringResource(R.string.bot_file_which), style = MaterialTheme.typography.titleLarge)
    }
    Row(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = words,
            onValueChange = { words = it },
            label = { Text(stringResource(R.string.bot_sessions_search_action)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        TextButton(enabled = !ui.busy && words.isNotBlank(), onClick = {
            model.search(words, ui.list)
        }) { Text(stringResource(R.string.bot_sessions_search_action)) }
    }
    if (ui.failed) {
        TextButton(onClick = { model.search("", ui.list) }) { Text(stringResource(R.string.try_again)) }
    }
    if (reply == null) return
    val groups = remember(reply, ui.list) { reply.items.groupBy { if (ui.list) it.location else "" } }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(reply.coverage) { Text(it, color = MaterialTheme.colorScheme.error) }
        if (ui.list || reply.items.isEmpty()) {
            item { Text(stringResource(R.string.bot_sessions_returned_matches, reply.items.size)) }
        }
        groups.forEach { (location, cards) ->
            if (location.isNotBlank()) item { Text(location, style = MaterialTheme.typography.titleSmall) }
            items(cards) { card ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        BotFileDetails(card, namesOnly = ui.list)
                        if (card.drafts.size > 1) {
                            card.drafts.forEachIndexed { index, id ->
                                TextButton(enabled = !ui.busy, onClick = { model.choose(card, id) }) {
                                    Text(stringResource(R.string.migration_bar_open) + " " + (index + 1))
                                }
                            }
                        } else if (ui.list || card.readOnly.isEmpty() || card.preview.isNotEmpty()) {
                            TextButton(enabled = !ui.busy, onClick = { model.choose(card) }) {
                                Text(stringResource(R.string.migration_bar_open))
                            }
                        }
                        if (card.handOver && !ui.list) Row {
                            listOf(R.string.share, R.string.bot_file_export).forEach { label ->
                                TextButton(enabled = !ui.busy, onClick = { handing = card to label }) {
                                    Text(stringResource(label))
                                }
                            }
                        }
                    }
                }
            }
        }
        if (reply.more > 0) item {
            TextButton(enabled = ui.canList, onClick = { model.search("", true) }) {
                Text(stringResource(R.string.bot_run_show_more) + " (" + reply.more + ")")
            }
        }
    }
    handing?.let { (card, action) ->
        BotFileConfirm(action, R.string.bot_file_warning, dismiss = { handing = null }) {
            handing = null
            model.handOver(card, action == R.string.share)
        }
    }
}

/** Use the same current metadata in the transcript and in the picker. */
@Composable
internal fun BotFileDetails(card: BotFileCard, namesOnly: Boolean = false) {
    Text(card.name, style = MaterialTheme.typography.titleMedium)
    Text(card.path, style = MaterialTheme.typography.bodySmall)
    if (card.why.isNotEmpty()) Text(card.why)
    if (namesOnly) return
    val size = Formatter.formatFileSize(LocalContext.current, card.size)
    Text(listOf(card.location, size).joinToString(" · "))
    BotFileWriter(card.writer, card.modifiedSeconds)
    if (card.preview.isNotEmpty()) Text(card.preview, fontFamily = FontFamily.Monospace)
    if (card.readOnly.isNotEmpty()) Text(stringResource(R.string.bot_file_cant_edit))
    if (card.drafts.isNotEmpty()) Text(stringResource(R.string.bot_file_draft))
    if (card.openIn.isNotEmpty()) Text(stringResource(R.string.bot_file_open_in, card.openIn, card.openOn))
}

/** The change credit is the one the host saw at the version check. */
@Composable
private fun BotFileWriter(writer: String, changed: Long) {
    val time = if (changed > 0) DateFormat.getDateTimeInstance().format(Date(changed * 1000L)) else ""
    val parts = listOf(writer, time).filter(String::isNotBlank)
    if (parts.isNotEmpty()) Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
}

/** Keep each consequential choice explicit. Back keeps the saved checkpoint. */
@Composable
private fun BotFileConflict(conflict: BotFileRevision, busy: Boolean, model: BotFileScreenModel) {
    Text(stringResource(R.string.bot_file_conflict), style = MaterialTheme.typography.titleMedium)
    BotFileWriter(conflict.writer, conflict.changedSeconds)
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            SelectionContainer { Text(conflict.text, fontFamily = FontFamily.Monospace) }
        }
        listOf(
            BotFileChoice.Mine to R.string.bot_file_keep,
            BotFileChoice.Theirs to R.string.bot_file_take,
            BotFileChoice.Copy to R.string.bot_file_copy,
            BotFileChoice.Resolve to R.string.bot_file_resolve,
        ).forEach { (choice, label) ->
            TextButton(enabled = !busy, onClick = { model.save(choice) }) { Text(stringResource(label)) }
        }
    }
}

/** Share and Export require a saved revision. The warning precedes the platform picker. */
@Composable
private fun BotFileActions(ui: BotFileUi, file: BotFileRevision, model: BotFileScreenModel) {
    var confirm by remember(file.session) { mutableStateOf<Int?>(null) }
    var finding by remember(file.session) { mutableStateOf(false) }
    when {
        ui.waiter.isNotBlank() -> Text(ui.waiter + " · " + stringResource(R.string.bot_file_wants))
        file.readOnly.isNotEmpty() -> Text(stringResource(R.string.calendar_links_read_only) + " · " + file.readOnly)
        file.state == "waiting" -> Text(stringResource(R.string.bot_file_waiting))
        ui.dirty -> Text(stringResource(R.string.bot_file_draft))
        file.state == "merged" -> {
            Text(stringResource(R.string.bot_file_merged))
            BotFileWriter(file.writer, file.changedSeconds)
        }
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        TextButton(onClick = { finding = !finding }) { Text(stringResource(R.string.bot_sessions_search_action)) }
        TextButton(enabled = ui.undo, onClick = { model.history(false) }) {
            Text(stringResource(R.string.burner_undo))
        }
        TextButton(enabled = ui.redo, onClick = { model.history(true) }) {
            Text(stringResource(R.string.bot_file_redo))
        }
        if (ui.dirty) {
            TextButton(enabled = ui.canDiscard, onClick = { confirm = R.string.burner_discard }) {
                Text(stringResource(R.string.burner_discard))
            }
        } else {
            listOf(R.string.share, R.string.bot_file_export).forEach { label ->
                TextButton(enabled = ui.canExport, onClick = { confirm = label }) { Text(stringResource(label)) }
            }
        }
    }
    if (finding) {
        Row(Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = ui.query,
                onValueChange = { model.find(it, false) },
                supportingText = { Text(stringResource(R.string.bot_sessions_returned_matches, ui.matches)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            TextButton(enabled = ui.canAdvance, onClick = { model.find(ui.query, true) }) {
                Text(stringResource(R.string.next))
            }
        }
    }
    confirm?.let { action ->
        val discard = action == R.string.burner_discard
        val warning = if (discard) R.string.bot_file_draft else R.string.bot_file_warning
        BotFileConfirm(action, warning, dismiss = { confirm = null }) {
            confirm = null
            if (discard) model.back(discard = true) else model.export(action == R.string.share)
        }
    }
}

/** Nothing leaves sidecar, and no edit is dropped, before the person said so under its warning. */
@Composable
private fun BotFileConfirm(action: Int, warning: Int, dismiss: () -> Unit, confirm: () -> Unit) {
    FoldSafeAlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(action)) },
        text = { Text(stringResource(warning)) },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = { Button(onClick = confirm) { Text(stringResource(action)) } },
    )
}
