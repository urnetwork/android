package com.bringyour.network.ui.bot.files

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.bot.programs.DiffLine
import com.bringyour.network.ui.bot.programs.strings
import com.bringyour.network.ui.bot.programs.toUi
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.FileEditorCard
import com.bringyour.sdk.FileEditorText
import com.bringyour.sdk.FileEditorView

/** T43 to T46, a file and those it may be (sdk, file_editor_view.go), without the text. */
@Immutable
internal data class BotFileUi(
    val version: Long = 0,
    // nothing was asked for: there is no screen
    val closed: Boolean = true,
    val path: String = "",
    val words: String = "",
    val namesOnly: Boolean = false,
    // null until they are read
    val cards: List<BotFileCard>? = null,
    val moreCount: Int = 0,
    // where was looked, or could not be
    val coverage: List<String> = emptyList(),
    val file: BotFile? = null,
    val conflict: BotFileConflict? = null,
    // rises when the text is not what the person typed
    val textRevision: Long = 0,
    val cursor: Int = 0,
    val find: String = "",
    val matchCount: Int = 0,
    // an agent waits to change this file, untrusted
    val waiter: String = "",
    val busy: Boolean = false,
    // an Sdk.FileEditorAct* value
    val failedId: String = "",
    val offline: Boolean = false,
    val dirty: Boolean = false,
    val editable: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val canSave: Boolean = false,
    val canDiscard: Boolean = false,
    val canExport: Boolean = false,
    val canSearch: Boolean = false,
    val canAdvance: Boolean = false,
)

/** A file found: no permission to open or change it. Its words are untrusted. */
@Immutable
internal data class BotFileCard(
    val key: String,
    val name: String,
    val path: String,
    val location: String,
    val preview: String,
    val why: String,
    val readOnly: String,
    val writer: String,
    val changedAtMillis: Long,
    val byteCount: Long,
    val draftIds: List<String>,
)

@Immutable
internal data class BotFile(
    val path: String,
    // why it can only be read
    val readOnly: String,
    // opened, draft, waiting, saved, merged, copied or draft_kept
    val stateId: String,
    val writer: String,
    val changedAtMillis: Long,
    val editByteCount: Long,
)

/** Someone else's change to the same file: a line removed is the person's, one added is the other's. */
@Immutable
internal data class BotFileConflict(val writer: String, val changedAtMillis: Long, val changes: List<DiffLine>)

/** The text of one revision. It is held here alone, never where the screen's state is saved. */
internal class BotFileText(val revision: Long, val text: String, val cursor: Int)

internal fun FileEditorView.toUi() = BotFileUi(
    version = version,
    closed = closed,
    path = path,
    words = words,
    namesOnly = namesOnly,
    cards = cards?.let { found -> sdkValues(found.len(), found::get, FileEditorCard::toUi) },
    moreCount = moreCount.toInt(),
    coverage = coverage?.strings().orEmpty(),
    file = file?.let { BotFile(it.path, it.readOnly, it.state, it.writer, it.changedAtMillis, it.editByteCount) },
    conflict = conflict?.let { BotFileConflict(it.writer, it.changedAtMillis, it.changes.toUi()) },
    textRevision = textRevision,
    cursor = cursor.toInt(),
    find = find,
    matchCount = matchCount.toInt(),
    waiter = waiter,
    busy = busy,
    failedId = failed,
    offline = offline,
    dirty = dirty,
    editable = editable,
    canUndo = canUndo,
    canRedo = canRedo,
    canSave = canSave,
    canDiscard = canDiscard,
    canExport = canExport,
    canSearch = canSearch,
    canAdvance = canAdvance,
)

internal fun FileEditorCard.toUi() = BotFileCard(
    key = key,
    name = name,
    path = path,
    location = location,
    preview = preview,
    why = why,
    readOnly = readOnly,
    writer = writer,
    changedAtMillis = changedAtMillis,
    byteCount = byteCount,
    draftIds = draftIds.strings(),
)

internal fun FileEditorText.toUi() = BotFileText(revision, text, cursor.toInt())
