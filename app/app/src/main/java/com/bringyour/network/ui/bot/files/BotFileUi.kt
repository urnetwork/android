package com.bringyour.network.ui.bot.files

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.bot.files.document.DocumentUi
import com.bringyour.network.ui.bot.files.document.toUi
import com.bringyour.network.ui.bot.programs.DiffLine
import com.bringyour.network.ui.bot.programs.strings
import com.bringyour.network.ui.bot.programs.toUi
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.FileEditorCard
import com.bringyour.sdk.FileEditorText
import com.bringyour.sdk.FileEditorView
import com.bringyour.sdk.Sdk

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
    // names stand already, and the sessions, the contents and the mail are still looked in
    val reading: Boolean = false,
    // found by a mail that the person deleted: they stand apart, folded away
    val deletedCards: List<BotFileCard> = emptyList(),
    val deletedCount: Int = 0,
    // where was looked, or could not be
    val coverage: List<String> = emptyList(),
    // how many repositories were not looked in because this phone put their names away, and the line of `coverage` that says so
    val awayCount: Int = 0,
    val awayLine: String = "",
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
    // those of awayCount too
    val canSearchMore: Boolean = false,
    val canAdvance: Boolean = false,
    // the file where it is more than plain text
    val document: DocumentUi? = null,
) {
    /** The file is drawn as its text: a text file, or a document that the person switched to its text. */
    val showsText: Boolean get() = document == null || document.showsId == Sdk.FileDocumentShowsText
}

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
    val change: BotFileChange,
    val byteCount: Long,
    val draftIds: List<String>,
    // the mail it was found by, null for another reason, which is [why]
    val mail: BotFileMail? = null,
    // the editor can't take the file, so Share and Export stand on its card
    val handOver: Boolean = false,
    // the person's own editor that has the file open now and the device it is on, both untrusted; "" for none
    val openIn: String = "",
    val openOn: String = "",
)

/** Who changed a file, and where: an Sdk.FileEditorBy* value, "" where it is not known, and names that are untrusted. */
@Immutable
internal data class BotFileChange(val byId: String = "", val writer: String = "", val device: String = "", val atMillis: Long = 0, val now: Boolean = false)

/** What a mail says of a file, in its sender's own words. It is someone's mail, so it is never printed. */
@Immutable
internal data class BotFileMail(
    val messageId: String,
    // the person wrote it
    val own: Boolean,
    val from: String,
    val words: String,
    // what of the words was searched for, in UTF-16
    val marks: List<IntRange>,
    val atMillis: Long,
) {
    override fun toString() = "BotFileMail"
}

@Immutable
internal data class BotFile(
    val path: String,
    // why it can only be read
    val readOnly: String,
    // opened, draft, waiting, saved, merged, copied or draft_kept
    val stateId: String,
    val change: BotFileChange,
    val editByteCount: Long,
)

/** Someone else's change to the same file: a line removed is the person's, one added is the other's. Only a text can be resolved here. */
@Immutable
internal data class BotFileConflict(val change: BotFileChange, val changes: List<DiffLine>, val canResolve: Boolean = true)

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
    reading = reading,
    deletedCards = deletedCards?.let { found -> sdkValues(found.len(), found::get, FileEditorCard::toUi) }.orEmpty(),
    deletedCount = deletedCount.toInt(),
    coverage = coverage?.strings().orEmpty(),
    awayCount = awayCount.toInt(),
    awayLine = awayLine,
    file = file?.let { BotFile(it.path, it.readOnly, it.state, BotFileChange(it.changedById, it.writer, it.writerDevice, it.changedAtMillis, it.changedNow), it.editByteCount) },
    conflict = conflict?.let { BotFileConflict(BotFileChange(it.changedById, it.writer, it.writerDevice, it.changedAtMillis), it.changes.toUi(), it.canResolve) },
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
    canSearchMore = canSearchMore,
    canAdvance = canAdvance,
    document = document?.toUi(),
)

internal fun FileEditorCard.toUi() = BotFileCard(
    key = key,
    name = name,
    path = path,
    location = location,
    preview = preview,
    why = why,
    readOnly = readOnly,
    change = BotFileChange(changedById, writer, writerDevice, changedAtMillis, changedNow),
    byteCount = byteCount,
    draftIds = draftIds.strings(),
    mail = if (whyKindId != Sdk.FileEditorWhyMail && whyKindId != Sdk.FileEditorWhyMailYou) {
        null
    } else {
        BotFileMail(
            whyMessageId, own = whyKindId == Sdk.FileEditorWhyMailYou, whyFrom, whyWords,
            whyMarks?.let { marks -> sdkValues(marks.len(), marks::get) { it.toInt() }.chunked(2) { (start, end) -> start until end } }.orEmpty(), whyMillis,
        )
    },
    handOver = handOver,
    openIn = openIn,
    openOn = openOn,
)

internal fun FileEditorText.toUi() = BotFileText(revision, text, cursor.toInt())
