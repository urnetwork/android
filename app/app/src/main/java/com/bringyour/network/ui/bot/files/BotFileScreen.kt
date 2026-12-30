package com.bringyour.network.ui.bot.files

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.bringyour.network.R
import com.bringyour.network.ui.account.filelinks.FileLinkSheets
import com.bringyour.network.ui.account.filelinks.FileLinksViewModel
import com.bringyour.network.ui.account.filelinks.FileToShare
import com.bringyour.network.ui.bot.files.document.DocumentActions
import com.bringyour.network.ui.bot.files.document.DocumentLines
import com.bringyour.network.ui.bot.files.document.DocumentModel
import com.bringyour.network.ui.bot.files.document.DocumentReads
import com.bringyour.network.ui.bot.files.document.DocumentState
import com.bringyour.network.ui.bot.files.document.DocumentView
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
import com.bringyour.network.ui.kit.kitIconColors
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.awaitCancellation

/** What the file's pages ask the editor for. */
internal interface BotFileActions {
    fun search(words: String, namesOnly: Boolean) = Unit

    /** Looks in the repositories too whose names this phone put away. */
    fun searchMore() = Unit

    /** Names answer at each letter; the rest is looked in once the typing rests. */
    fun type(words: String) = Unit
    fun choose(key: String, draftId: String) = Unit
    fun edit(revision: Long, edit: BotFileEdit, cursor: Int) = Unit
    fun history(forward: Boolean) = Unit
    fun find(words: String, next: Boolean) = Unit

    // "" for the text as it is, or what to do with a conflict: mine, theirs, copy or resolve
    fun save(choice: String) = Unit
    fun export(share: Boolean) = Unit

    /** Shares or exports a file that the editor can't take, straight from its card. */
    fun handOver(path: String, share: Boolean) = Unit
    fun back(discard: Boolean) = Unit
}

/** What the editor does for its pages. */
internal class BotFileModelActions(private val model: BotFileScreenModel, private val toAnApp: () -> Unit = {}) : BotFileActions {
    override fun search(words: String, namesOnly: Boolean) = model.act { search(words, namesOnly) }
    override fun searchMore() = model.act { searchMore() }
    override fun type(words: String) = model.act { type(words) }
    override fun choose(key: String, draftId: String) = model.act { choose(key, draftId) }
    override fun edit(revision: Long, edit: BotFileEdit, cursor: Int) =
        model.act { editRange(revision, edit.start.toLong(), edit.end.toLong(), edit.text, cursor.toLong()) }
    override fun history(forward: Boolean) = model.act { history(forward) }
    override fun find(words: String, next: Boolean) = model.act { find(words, next) }
    override fun save(choice: String) = model.act { save(choice) }
    override fun export(share: Boolean) {
        toAnApp()
        model.act { export(share) }
    }
    override fun handOver(path: String, share: Boolean) {
        toAnApp()
        model.act { handOver(path, share) }
    }
    override fun back(discard: Boolean) = model.act { back(discard) }
}

/**
 * The file over the run, until the person goes back. No tool call, event or
 * answer opens one. A file of a Go app's source leads to its build ([onBuild]),
 * and the line of a mail that a file was found by to that mail ([onMail]).
 */
@Composable
internal fun BotFileScreen(
    model: BotFileScreenModel,
    host: BotFileHost,
    onBuild: ((path: String) -> Unit)? = null,
    onMail: ((messageId: String) -> Unit)? = null,
    links: FileLinksViewModel = hiltViewModel(),
) {
    val shown by model.shown.collectAsStateWithLifecycle()
    if (shown.ui.closed) return
    val actions = remember(model, host) { BotFileModelActions(model, host::toAnApp) }
    val document = remember(model) { DocumentModel(model) }
    host.Pickers()
    BotFileFrame(
        shown, actions, onHidden = { model.act { checkpoint() } }, onBuild, onMail,
        onLink = { file -> links.sheets.share(FileToShare(file.path.substringAfterLast('/')) { host.copyToShare(model) }) },
        document, document,
    )
    FileLinkSheets(links)
}

/** T44 to T46 in their frame, drawn from state alone. */
@Composable
internal fun BotFileFrame(
    shown: BotFileShown,
    actions: BotFileActions,
    onHidden: () -> Unit = {},
    onBuild: ((path: String) -> Unit)? = null,
    onMail: ((messageId: String) -> Unit)? = null,
    onLink: ((BotFile) -> Unit)? = null,
    documentActions: DocumentActions = NoDocument,
    reads: DocumentReads = NoDocument,
) {
    val ui = shown.ui
    val file = ui.file
    val conflict = ui.conflict
    when {
        file == null -> FilesFrame(ui, actions, onMail)
        conflict != null -> ConflictFrame(ui, file, conflict, actions)
        shown.text != null || !ui.showsText -> EditorFrame(shown, ui, file, actions, documentActions, reads, onHidden, onBuild, onLink)
    }
}

private object NoDocument : DocumentActions, DocumentReads

/** T44: the text, or the document, with one quiet line for where it stands. */
@Composable
private fun EditorFrame(
    shown: BotFileShown,
    ui: BotFileUi,
    file: BotFile,
    actions: BotFileActions,
    documentActions: DocumentActions,
    reads: DocumentReads,
    onHidden: () -> Unit,
    onBuild: ((path: String) -> Unit)?,
    onLink: ((BotFile) -> Unit)?,
) {
    val document = ui.document
    val text = shown.text
    val typing = remember(file.path) { BotFileTyping(actions::edit) }
    remember(typing, text) { text?.let(typing::take) }
    val state = remember(file.path, documentActions) { DocumentState(documentActions) }
    var finding by rememberSaveable(file.path) { mutableStateOf(false) }
    // a string resource, what the person is asked before it is done
    var asking by remember(file.path) { mutableStateOf<Int?>(null) }
    // what was typed comes first, whatever is done with the file
    val after = { act: () -> Unit ->
        typing.flush()
        state.after(act)
    }
    val back = { after { actions.back(false) } }
    val save = { after { actions.save("") } }
    val move = { forward: Boolean -> after { actions.history(forward) } }
    val find = {
        finding = !finding
        if (!finding) actions.find("", false)
    }
    BackHandler { if (!state.stepBack()) { if (finding) find() else back() } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, typing, state) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                awaitCancellation()
            } finally {
                // the app is left: what was typed is kept as a draft
                typing.flush()
                state.flush()
                onHidden()
            }
        }
    }
    val savesAs = document?.picture?.savesAs.orEmpty()
    KitScreen(
        title = untrusted(file.path.substringAfterLast('/')),
        onBack = back,
        action = if (file.readOnly.isNotEmpty() || savesAs.isNotEmpty()) null else {
            KitAction(stringResource(if (ui.waiter.isEmpty()) R.string.save else R.string.bot_file_save_now), enabled = ui.canSave, onClick = save)
        },
        // a name needs more room than the bar has
        primary = if (file.readOnly.isNotEmpty() || savesAs.isEmpty()) null else {
            KitAction(stringResource(R.string.file_doc_save_as, untrusted(savesAs)), enabled = ui.canSave, onClick = save)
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
            // a link is for this network alone, and its sheet asks
            if (ui.canExport && onLink != null) KitAction(stringResource(R.string.filelink_make)) { onLink(file) } else null,
            if (ui.canExport) KitAction(stringResource(R.string.bot_file_export)) { asking = R.string.bot_file_export } else null,
            // a file that nothing here draws has it as its button
            if (document != null && document.canOpenElsewhere && document.elsewhereId != Sdk.FileElsewhereOut && document.showsId != Sdk.FileDocumentShowsFacts) {
                KitAction(stringResource(R.string.file_doc_elsewhere)) { after(documentActions::openElsewhere) }
            } else {
                null
            },
            if (ui.canDiscard) KitAction(stringResource(R.string.burner_discard), danger = true) { asking = R.string.burner_discard } else null,
        ),
    ) {
        // what was not done says that the changes are kept too
        val stands = fileProblem(ui) ?: fileStands(ui, file)
        val lines = @Composable {
            if (document == null) {
                KitNote(stands)
            } else {
                DocumentLines(document, stands, shown.refusal, documentActions) { source -> after { documentActions.showSource(source) } }
            }
        }
        val history = @Composable { HistoryTools(ui, move) }
        val search = @Composable { FindTool(finding, find) }
        val keys = { event: KeyEvent -> document != null && fileKey(event, ui, save, move) { if (!finding) finding = true } }
        if (document != null && !ui.showsText) {
            DocumentView(
                document, file, shown.acts, shown.refusal, state, reads, documentActions, ui.editable, keys,
                if (finding) { { FindRow(ui, actions) } } else null, lines, history, search,
            )
        } else {
            Column(
                Modifier.fillMaxSize().onPreviewKeyEvent(keys).padding(horizontal = KitSpace.edge),
                verticalArrangement = Arrangement.spacedBy(KitSpace.s),
            ) {
                lines()
                BotFileField(typing, ui, Modifier.weight(1f))
                if (finding) FindRow(ui, actions)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    history()
                    search()
                }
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
    file.stateId == "merged" -> kitFacts(stringResource(R.string.bot_file_merged), changedBy(file.change)).orEmpty()
    else -> kitFacts(untrusted(file.path.substringBeforeLast('/', "")), changedBy(file.change)).orEmpty()
}

/** "Changed 3 hr. ago by Codex on laptop", "Changed just now by you": with what is known of it. */
@Composable
internal fun changedBy(change: BotFileChange): String? {
    val you = change.byId == Sdk.FileEditorByYou
    val writer = untrusted(change.writer)
    // a device is said with who used it
    val device = if (you || writer.isNotEmpty()) untrusted(change.device) else ""
    if (change.now) {
        return when {
            you && device.isNotEmpty() -> stringResource(R.string.bot_file_changed_now_you_on, device)
            you -> stringResource(R.string.bot_file_changed_now_you)
            device.isNotEmpty() -> stringResource(R.string.bot_file_changed_now_by_on, writer, device)
            writer.isNotEmpty() -> stringResource(R.string.bot_file_changed_now_by, writer)
            else -> stringResource(R.string.bot_file_changed_now)
        }
    }
    if (change.atMillis == 0L) return writer.ifEmpty { null }
    val time = pageTime(change.atMillis)
    return when {
        you && device.isNotEmpty() -> stringResource(R.string.bot_file_changed_you_on, time, device)
        you -> stringResource(R.string.bot_file_changed_you, time)
        device.isNotEmpty() -> stringResource(R.string.bot_file_changed_by_on, time, writer, device)
        writer.isNotEmpty() -> stringResource(R.string.bot_file_changed_by, time, writer)
        else -> stringResource(R.string.bot_file_changed, time)
    }
}

/** What was not done. Leaving and saving keep the draft, and say so. */
@Composable
private fun fileProblem(ui: BotFileUi): String? = when (ui.failedId) {
    "" -> null
    Sdk.FileEditorActSave, Sdk.FileEditorActDraft -> stringResource(if (ui.offline) R.string.bot_file_save_offline else R.string.bot_file_save_failed)
    Sdk.FileEditorActExport -> stringResource(R.string.bot_file_export_failed)
    else -> stringResource(R.string.load_failed)
}

/** Over the keyboard, under the thumb. */
@Composable
private fun HistoryTools(ui: BotFileUi, onMove: (forward: Boolean) -> Unit) {
    IconButton(onClick = { onMove(false) }, enabled = ui.canUndo, colors = kitIconColors()) {
        Icon(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.burner_undo))
    }
    IconButton(onClick = { onMove(true) }, enabled = ui.canRedo, colors = kitIconColors()) {
        Icon(Icons.AutoMirrored.Filled.Redo, stringResource(R.string.bot_file_redo))
    }
}

@Composable
private fun FindTool(finding: Boolean, onFind: () -> Unit) {
    IconButton(onClick = onFind, colors = kitIconColors()) {
        Icon(Icons.Filled.Search, stringResource(if (finding) R.string.done else R.string.bot_sessions_search_action))
    }
}

/** Ctrl or Cmd with S, Z, Shift and Z, and F, in every document. */
private fun fileKey(event: KeyEvent, ui: BotFileUi, onSave: () -> Unit, onMove: (forward: Boolean) -> Unit, onFind: () -> Unit): Boolean {
    if (event.type != KeyEventType.KeyDown || !(event.isCtrlPressed || event.isMetaPressed) || event.isAltPressed) return false
    when {
        event.key == Key.S && !event.isShiftPressed -> if (ui.canSave) onSave()
        // what is typed and not told yet is taken back as well, so the sdk says whether there is anything
        event.key == Key.Z -> onMove(event.isShiftPressed)
        event.key == Key.F && !event.isShiftPressed -> onFind()
        else -> return false
    }
    return true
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
    val changed = changedBy(conflict.change)
    val sides = "− $yours   + $theirs"
    val problem = fileProblem(ui)
    BackHandler { actions.back(false) }
    KitScreen(
        title = stringResource(R.string.bot_file_conflict),
        onBack = { actions.back(false) },
        foot = if (problem == null && !conflict.canResolve) null else {
            {
                problem?.let { KitNote(it, Modifier.padding(bottom = KitSpace.s)) }
                if (conflict.canResolve) {
                    KitButton(
                        KitAction(stringResource(R.string.bot_file_resolve), enabled = !ui.busy) { actions.save("resolve") },
                        KitWeight.Primary,
                        fill = true,
                        busy = ui.busy,
                    )
                }
            }
        },
    ) {
        KitColumn {
            group("file") { KitRow(title = untrusted(file.path.substringAfterLast('/')), supporting = changed) }
            // two pictures or two workbooks have no lines to stand beside each other
            if (conflict.canResolve || conflict.changes.isNotEmpty()) {
                note(sides, key = "sides")
                block("changes") {
                    if (conflict.changes.isEmpty()) KitNote(stringResource(R.string.bot_file_unseen)) else DiffText(conflict.changes, added = theirs, removed = yours)
                }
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
