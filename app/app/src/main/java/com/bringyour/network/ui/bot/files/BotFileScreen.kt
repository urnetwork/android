package com.bringyour.network.ui.bot.files

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.bringyour.network.R
import com.bringyour.network.ui.bot.programs.DiffText
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.awaitCancellation

/** What the file's pages ask the editor for. */
internal interface BotFileActions {
    fun search(words: String, namesOnly: Boolean) = Unit
    fun choose(key: String, draftId: String) = Unit
    fun edit(revision: Long, edit: BotFileEdit, cursor: Int) = Unit
    fun history(forward: Boolean) = Unit
    fun find(words: String, next: Boolean) = Unit

    // "" for the text as it is, or what to do with a conflict: mine, theirs, copy or resolve
    fun save(choice: String) = Unit
    fun export(share: Boolean) = Unit
    fun back(discard: Boolean) = Unit
}

/** What the editor does for its pages. */
internal class BotFileModelActions(private val model: BotFileScreenModel) : BotFileActions {
    override fun search(words: String, namesOnly: Boolean) = model.act { search(words, namesOnly) }
    override fun choose(key: String, draftId: String) = model.act { choose(key, draftId) }
    override fun edit(revision: Long, edit: BotFileEdit, cursor: Int) =
        model.act { editRange(revision, edit.start.toLong(), edit.end.toLong(), edit.text, cursor.toLong()) }
    override fun history(forward: Boolean) = model.act { history(forward) }
    override fun find(words: String, next: Boolean) = model.act { find(words, next) }
    override fun save(choice: String) = model.act { save(choice) }
    override fun export(share: Boolean) = model.act { export(share) }
    override fun back(discard: Boolean) = model.act { back(discard) }
}

/**
 * The file over the run, until the person goes back. No tool call, event or
 * answer opens one. A file of a Go app's source leads to its build ([onBuild]).
 */
@Composable
internal fun BotFileScreen(model: BotFileScreenModel, host: BotFileHost, onBuild: ((path: String) -> Unit)? = null) {
    val shown by model.shown.collectAsStateWithLifecycle()
    if (shown.ui.closed) return
    val actions = remember(model) { BotFileModelActions(model) }
    host.Pickers()
    BotFileFrame(shown, actions, onHidden = { model.act { checkpoint() } }, onBuild)
}

/** T44 to T46 in their frame, drawn from state alone. */
@Composable
internal fun BotFileFrame(shown: BotFileShown, actions: BotFileActions, onHidden: () -> Unit = {}, onBuild: ((path: String) -> Unit)? = null) {
    val ui = shown.ui
    val file = ui.file
    val conflict = ui.conflict
    when {
        file == null -> FilesFrame(ui, actions)
        conflict != null -> ConflictFrame(ui, file, conflict, actions)
        shown.text != null -> EditorFrame(ui, file, shown.text, actions, onHidden, onBuild)
    }
}

/** T44: the text, with one quiet line for where it stands. */
@Composable
private fun EditorFrame(
    ui: BotFileUi,
    file: BotFile,
    text: BotFileText,
    actions: BotFileActions,
    onHidden: () -> Unit,
    onBuild: ((path: String) -> Unit)?,
) {
    val typing = remember(file.path) { BotFileTyping(actions::edit) }
    remember(typing, text) { typing.take(text) }
    var finding by rememberSaveable(file.path) { mutableStateOf(false) }
    // a string resource, what the person is asked before it is done
    var asking by remember(file.path) { mutableStateOf<Int?>(null) }
    val back = {
        typing.flush()
        actions.back(false)
    }
    BackHandler { if (finding) finding = false else back() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, typing) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                awaitCancellation()
            } finally {
                // the app is left: what was typed is kept as a draft
                typing.flush()
                onHidden()
            }
        }
    }
    KitScreen(
        title = untrusted(file.path.substringAfterLast('/')),
        onBack = back,
        modifier = Modifier.imePadding(),
        action = if (file.readOnly.isNotEmpty()) null else {
            KitAction(stringResource(if (ui.waiter.isEmpty()) R.string.save else R.string.bot_file_save_now), enabled = ui.canSave) {
                typing.flush()
                actions.save("")
            }
        },
        overflow = listOfNotNull(
            // what is saved is what is built
            if (onBuild != null && goSource(file.path)) {
                KitAction(stringResource(R.string.go_app_build), enabled = !ui.dirty) {
                    back()
                    onBuild(file.path)
                }
            } else {
                null
            },
            if (ui.canExport) KitAction(stringResource(R.string.share)) { asking = R.string.share } else null,
            if (ui.canExport) KitAction(stringResource(R.string.bot_file_export)) { asking = R.string.bot_file_export } else null,
            if (ui.canDiscard) KitAction(stringResource(R.string.burner_discard), danger = true) { asking = R.string.burner_discard } else null,
        ),
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = KitSpace.edge), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            // what was not done says that the changes are kept too
            KitNote(fileProblem(ui) ?: fileStands(ui, file))
            BotFileField(typing, ui, Modifier.weight(1f))
            if (finding) FindRow(ui, actions)
            EditorTools(ui, typing, actions, finding) {
                finding = !finding
                if (!finding) actions.find("", false)
            }
        }
    }
    asking?.let { act ->
        val discard = act == R.string.burner_discard
        KitConfirm(
            title = stringResource(act),
            body = stringResource(if (discard) R.string.bot_file_discard_body else R.string.bot_file_warning),
            confirm = KitAction(stringResource(act), danger = discard) {
                asking = null
                if (discard) actions.back(true) else actions.export(act == R.string.share)
            },
            onDismiss = { asking = null },
        )
    }
}

/** A file that a Go app is built from (T73). */
internal fun goSource(path: String): Boolean = path.endsWith(".go") || path.substringAfterLast('/') == "go.mod"

/** What stands between the person and this file, or where it is: the first of them that is true. */
@Composable
private fun fileStands(ui: BotFileUi, file: BotFile): String = when {
    ui.waiter.isNotEmpty() -> kitFacts(stringResource(R.string.bot_file_wants), untrusted(ui.waiter)).orEmpty()
    file.readOnly.isNotEmpty() -> kitFacts(stringResource(R.string.calendar_links_read_only), untrusted(file.readOnly)).orEmpty()
    file.stateId == "waiting" -> stringResource(R.string.bot_file_waiting)
    ui.dirty -> stringResource(R.string.bot_file_draft)
    file.stateId == "merged" -> kitFacts(stringResource(R.string.bot_file_merged), changedBy(file.writer, file.changedAtMillis)).orEmpty()
    else -> kitFacts(untrusted(file.path.substringBeforeLast('/', "")), changedBy(file.writer, file.changedAtMillis)).orEmpty()
}

/** "Changed 14:02 by build-helper", with what is known of it. */
@Composable
internal fun changedBy(writer: String, atMillis: Long): String? = when {
    atMillis != 0L && writer.isNotEmpty() -> stringResource(R.string.bot_file_changed_by, pageTime(atMillis), untrusted(writer))
    atMillis != 0L -> stringResource(R.string.bot_file_changed, pageTime(atMillis))
    writer.isNotEmpty() -> untrusted(writer)
    else -> null
}

/** What was not done. Leaving and saving keep the draft, and say so. */
@Composable
private fun fileProblem(ui: BotFileUi): String? = when (ui.failedId) {
    "" -> null
    Sdk.FileEditorActSave, Sdk.FileEditorActDraft -> stringResource(if (ui.offline) R.string.bot_file_save_offline else R.string.bot_file_save_failed)
    Sdk.FileEditorActExport -> stringResource(R.string.bot_file_export_failed)
    else -> stringResource(R.string.load_failed)
}

/** Over the keyboard, under the thumb: undo, redo and find. */
@Composable
private fun EditorTools(ui: BotFileUi, typing: BotFileTyping, actions: BotFileActions, finding: Boolean, onFind: () -> Unit) {
    val move = { forward: Boolean ->
        typing.flush()
        actions.history(forward)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { move(false) }, enabled = ui.canUndo) {
            Icon(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.burner_undo), tint = if (ui.canUndo) TextPrimary else TextMuted)
        }
        IconButton(onClick = { move(true) }, enabled = ui.canRedo) {
            Icon(Icons.AutoMirrored.Filled.Redo, stringResource(R.string.bot_file_redo), tint = if (ui.canRedo) TextPrimary else TextMuted)
        }
        IconButton(onClick = onFind) {
            Icon(Icons.Filled.Search, stringResource(if (finding) R.string.done else R.string.bot_sessions_search_action), tint = TextPrimary)
        }
    }
}

@Composable
private fun FindRow(ui: BotFileUi, actions: BotFileActions) {
    var typed by remember { mutableStateOf(TextFieldValue(ui.find)) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            KitSearch(
                value = typed,
                onChange = {
                    val changed = it.text != typed.text
                    typed = it
                    if (changed) actions.find(it.text, false)
                },
                label = stringResource(R.string.bot_file_find, ui.matchCount),
                onSearch = { if (ui.canAdvance) actions.find(ui.find, true) },
            )
        }
        KitButton(KitAction(stringResource(R.string.next), enabled = ui.canAdvance) { actions.find(ui.find, true) }, KitWeight.Text)
    }
}

/** T45: who changed it and when, both texts line by line, then what to do with the two. */
@Composable
private fun ConflictFrame(ui: BotFileUi, file: BotFile, conflict: BotFileConflict, actions: BotFileActions) {
    val yours = stringResource(R.string.bot_file_yours)
    val theirs = stringResource(R.string.bot_file_theirs)
    val changed = changedBy(conflict.writer, conflict.changedAtMillis)
    val sides = "− $yours   + $theirs"
    BackHandler { actions.back(false) }
    KitScreen(
        title = stringResource(R.string.bot_file_conflict),
        onBack = { actions.back(false) },
        foot = {
            fileProblem(ui)?.let { KitNote(it, Modifier.padding(bottom = KitSpace.s)) }
            KitButton(
                KitAction(stringResource(R.string.bot_file_resolve), enabled = !ui.busy) { actions.save("resolve") },
                KitWeight.Primary,
                fill = true,
                busy = ui.busy,
            )
        },
    ) {
        KitColumn {
            group("file") { KitRow(title = untrusted(file.path.substringAfterLast('/')), supporting = changed) }
            note(sides, key = "sides")
            block("changes") {
                if (conflict.changes.isEmpty()) KitNote(stringResource(R.string.bot_file_unseen)) else DiffText(conflict.changes, added = theirs, removed = yours)
            }
            group("choices") {
                ChoiceRow(R.string.bot_file_copy, R.string.bot_file_copy_line, ui.busy) { actions.save("copy") }
                ChoiceRow(R.string.bot_file_keep, R.string.bot_file_keep_line, ui.busy) { actions.save("mine") }
                ChoiceRow(R.string.bot_file_take, R.string.bot_file_take_line, ui.busy) { actions.save("theirs") }
            }
        }
    }
}

@Composable
private fun ChoiceRow(title: Int, line: Int, busy: Boolean, onClick: () -> Unit) {
    KitRow(title = stringResource(title), supporting = stringResource(line), end = KitEnd.Go(), enabled = !busy, onClick = onClick)
}
