package com.bringyour.network.ui.account.storage

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitPart
import com.bringyour.network.ui.kit.KitProgress
import com.bringyour.network.ui.kit.KitProgressLines
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.wallet.BittensorDeviceAuthenticator
import com.bringyour.sdk.Sdk

/** What the app has of a start that the sdk doesn't know yet. */
internal data class TakeoutPress(
    val busy: Boolean = false,
    // the number of the prompt that waits for the person, 0 for none
    val unlock: Long = 0,
    // the phone wasn't unlocked
    val refused: Boolean = false,
    // the app may no longer write where the copy is
    val placeGone: Boolean = false,
    // where the copy is, to be opened, "" where this phone doesn't know
    val place: String = "",
)

/** Opens the page below, from where something of the person's ends: a plan, an account or a Team. Null where the app has no Sidecar. */
internal val LocalTakeout = compositionLocalOf<(() -> Unit)?> { null }

/**
 * "Take everything out first", before a deletion. It closes the question, which waits for no copy. Where the deletion
 * takes an [otherNetwork] than the one that is open here, a copy would have nothing of it: then it says where to make one.
 */
@Composable
internal fun TakeoutBeforeDelete(enabled: Boolean, otherNetwork: Boolean = false, onOpen: () -> Unit) {
    val open = LocalTakeout.current ?: return
    if (otherNetwork) {
        KitNote(stringResource(R.string.takeout_before_delete_personal), Modifier.padding(vertical = KitSpace.s), KitTone.Caution)
        return
    }
    KitButton(
        KitAction(stringResource(R.string.takeout_before_delete), enabled = enabled) {
            onOpen()
            open()
        },
        KitWeight.Secondary,
        Modifier.padding(vertical = KitSpace.s),
        fill = true,
    )
}

/** Account > Storage > Take everything out. No link, intent, notification or agent opens the picker or starts it: a tap here does. */
@Composable
internal fun TakeoutScreen(viewModel: TakeoutViewModel, onBack: () -> Unit) {
    val page = viewModel.takeout
    val start = viewModel.start
    val host by viewModel.hostState.collectAsState()
    val ui = page.shown()
    val picker = rememberLauncherForActivityResult(WritableFolder()) { start.picked(it) }
    val actions = remember(viewModel) {
        object : TakeoutActions {
            override fun refresh() = page.controller?.refresh() ?: Unit
            override fun setLogins(include: Boolean) = page.controller?.setLogins(include) ?: Unit
            override fun measure() = page.controller?.measure() ?: Unit
            override fun pick(word: String) {
                start.pick(goesOn = false, logins = page.snapshot?.logins == true, word)
                picker.launch(null)
            }

            override fun pickAgain(word: String) {
                start.pick(goesOn = true, logins = false, word)
                picker.launch(null)
            }

            override fun goOn(word: String) = start.goOn(word)
            override fun startOver() = page.controller?.clearStopped() ?: Unit
            override fun cancel() = page.controller?.cancel() ?: Unit
            override fun closeDone() {
                viewModel.forgetFolder()
                page.controller?.clearDone()
            }
            override fun unlocked(number: Long, unlocked: Boolean) = start.unlocked(number, unlocked)
        }
    }
    // counts what there is each time the page comes into sight, also after the picker, and once a copy was put away
    val copied = ui?.stateId in copyStates
    LaunchedEffect(page.holder, copied) { if (!copied) page.controller?.measure() }
    // a phone without a lock says what it asks for before the button is pressed
    LaunchedEffect(page.holder) { if (!viewModel.canUnlock()) page.controller?.cannotUnlock() }
    val place = remember(ui?.stateId, start.busy) { viewModel.copyFolder() }
    val gone = remember(ui?.stateId, start.busy) { ui?.stateId == Sdk.SidecarTakeoutStateStopped && !viewModel.holdsCopy() }
    TakeoutFrame(ui, host, TakeoutPress(start.busy, start.unlock, start.refused, gone, place), actions, onBack)
}

/** The page in its frame, drawn from state alone. */
@Composable
internal fun TakeoutFrame(ui: TakeoutUi?, host: SidecarHostState, press: TakeoutPress, actions: TakeoutActions, onBack: () -> Unit) {
    if (press.unlock != 0L) AskToUnlock(press.unlock, actions)
    var allLeft by rememberSaveable { mutableStateOf(false) }
    var allMissing by rememberSaveable { mutableStateOf(false) }
    // what was typed for the word, for the press that is next
    var typed by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val word = ui?.asksWord.orEmpty().takeIf { it.isNotEmpty() }?.let { asked -> TakeoutWord(asked, typed) { typed = it } }
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(read, host, empty = "", failed = stringResource(R.string.takeout_error_failed))
    val sections = TakeoutWords.of(ui)
    KitScreen(title = stringResource(R.string.takeout_title), onBack = onBack) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh) {
                when (ui?.stateId) {
                    null, "" -> Unit
                    Sdk.SidecarTakeoutStateRunning, Sdk.SidecarTakeoutStateWaiting -> running(ui, sections, actions)
                    Sdk.SidecarTakeoutStateStopped -> block("stopped") { Stopped(ui, press, word, actions) }
                    Sdk.SidecarTakeoutStateDone -> {
                        // never that a copy is ready which isn't whole
                        block("ended") { Ended(ui) }
                        missing(ui, sections, allMissing) { allMissing = true }
                        block("done") { Done(ui, press, actions) }
                    }
                    else -> {
                        offer(ui, sections, allLeft, allMissing, press, actions, onAllLeft = { allLeft = !allLeft }, onAllMissing = { allMissing = true })
                        block("begin") { Begin(ui, press, word, actions) }
                    }
                }
            }
        }
    }
}

/** The words of the page that stand outside its rows. */
private class TakeoutWords(
    val about: String, val measuring: String, val whole: String?, val left: String, val more: String, val warning: String, val plain: String,
    val parts: String?, val open: String, val missingNow: String,
) {
    companion object {
        @Composable
        fun of(ui: TakeoutUi?) = TakeoutWords(
            about = stringResource(R.string.takeout_about),
            measuring = stringResource(R.string.takeout_measuring),
            whole = if (ui == null || ui.byteCount <= 0) null else sizeOf(ui.byteCount, ui.about),
            left = stringResource(R.string.takeout_left_title),
            more = stringResource(R.string.bot_run_show_more),
            warning = stringResource(R.string.takeout_logins_warning),
            plain = stringResource(R.string.takeout_plain),
            parts = if (ui == null || ui.partByteCount <= 0) null else stringResource(R.string.takeout_parts, storageSize(ui.partByteCount)),
            open = stringResource(R.string.storage_export_open_app),
            missingNow = stringResource(R.string.takeout_missing_now),
        )
    }
}

// what isn't in the copy is folded away after these
private const val LEFT_SHOWN = 3
private const val MISSING_SHOWN = 5

/** What goes into the copy, what doesn't, and that anyone can read it: all before the button. */
private fun KitColumnScope.offer(
    ui: TakeoutUi,
    words: TakeoutWords,
    allLeft: Boolean,
    allMissing: Boolean,
    press: TakeoutPress,
    actions: TakeoutActions,
    onAllLeft: () -> Unit,
    onAllMissing: () -> Unit,
) {
    note(words.about, "about")
    if (ui.stateId == Sdk.SidecarTakeoutStateCounting) note(words.measuring, "measuring")
    // one that this app doesn't know has no row
    val parts = ui.parts.filter { it.id in partWords }
    if (parts.isNotEmpty()) {
        group("parts") {
            parts.forEach { part ->
                KitRow(
                    stringResource(checkNotNull(partWords[part.id])),
                    end = when {
                        0 < part.byteCount -> KitEnd.Value(sizeOf(part.byteCount, part.about))
                        // it couldn't be read, which is no 0
                        part.unread && part.count <= 0 -> KitEnd.None
                        else -> KitEnd.Value(kitCount(part.count))
                    },
                )
            }
        }
    }
    if (words.whole != null && parts.isNotEmpty()) note(words.whole, "whole")
    if (words.parts != null) note(words.parts, "zip")
    if (0 < ui.missingCount) {
        note(words.missingNow, "missing", KitTone.Caution)
        missing(ui, words, allMissing, onAllMissing)
    }
    val left = ui.left.filter { it.id in leftIds }
    if (left.isNotEmpty()) {
        title(words.left, "left")
        group("left:lines") {
            (if (allLeft) left else left.take(LEFT_SHOWN)).forEach { KitRow(leftLine(it), titleLines = KIT_WHOLE) }
        }
        if (LEFT_SHOWN < left.size && !allLeft) block("left:more") { KitButton(KitAction(words.more, onClick = onAllLeft), KitWeight.Text) }
    }
    if (ui.canLogins) {
        group("logins") {
            KitRow(
                stringResource(R.string.takeout_logins),
                titleLines = KIT_WHOLE,
                end = KitEnd.Switch(ui.logins, actions::setLogins, busy = (press.busy || ui.actId.isNotEmpty()) && !ui.willBegin),
                enabled = !ui.willBegin,
            )
        }
        note(words.warning, "logins:warning")
    }
    note(words.plain, "plain", KitTone.Caution)
}

/**
 * What the copy goes without, under the line that says so. The first few, and the rest on a tap. Once there is a copy it
 * names those that aren't shown here.
 */
private fun KitColumnScope.missing(ui: TakeoutUi, words: TakeoutWords, all: Boolean, onAll: () -> Unit) {
    // a part that this app doesn't know has no words
    val known = ui.missing.filter { it.partId in partWords || it.name.isNotEmpty() }
    val shown = if (all) known else known.take(MISSING_SHOWN)
    if (shown.isNotEmpty()) group("missing:lines") { shown.forEach { MissingRow(it) } }
    if (shown.size < known.size) block("missing:more") { KitButton(KitAction(words.more, onClick = onAll), KitWeight.Text) }
    val more = ui.missingCount - shown.size
    if (ui.stateId == Sdk.SidecarTakeoutStateDone && 0 < more) {
        block("missing:rest") { KitNote(countOf(R.plurals.takeout_missing_more, more)) }
    }
}

@Composable
private fun MissingRow(missing: TakeoutMissing) {
    val part = partWords[missing.partId]?.let { stringResource(it) }
    val name = missing.name.ifEmpty { null }?.let(::pageName)
    KitRow(
        title = if (part != null && name != null) stringResource(R.string.takeout_missing_named, part, name) else name ?: part.orEmpty(),
        titleLines = KIT_WHOLE,
        supporting = if (missing.count <= 0) null else countOf(R.plurals.takeout_missing_count, missing.count),
        end = if (missing.byteCount <= 0) KitEnd.None else KitEnd.Value(storageSize(missing.byteCount)),
    )
}

@Composable
private fun countOf(@PluralsRes words: Int, count: Long): String {
    val shown = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return pluralStringResource(words, shown, shown)
}

/** The word that a phone without a lock asks for, and what was typed for it. */
private class TakeoutWord(val asked: String, val typed: TextFieldValue, val onTyped: (TextFieldValue) -> Unit)

@Composable
private fun WordField(word: TakeoutWord, enabled: Boolean) {
    KitNote(stringResource(R.string.takeout_type_word_phone, word.asked), tone = KitTone.Caution)
    URTextInput(value = word.typed, onValueChange = word.onTyped, label = word.asked, enabled = enabled)
}

@Composable
private fun Begin(ui: TakeoutUi, press: TakeoutPress, word: TakeoutWord?, actions: TakeoutActions) {
    val busy = press.busy || ui.willBegin || ui.readingPlace || ui.actId.isNotEmpty()
    val uncounted = ui.stateId == Sdk.SidecarTakeoutStateIdle && ui.errorId.isNotEmpty()
    val placed = ui.place.isNotEmpty() && 0 <= ui.freeByteCount
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        val wrong = when {
            press.refused -> stringResource(R.string.takeout_error_unlock)
            ui.errorId.isNotEmpty() -> stringResource(takeoutError(ui.errorId))
            placed && !ui.hasRoom -> stringResource(R.string.takeout_no_room, storageSize(ui.needByteCount), storageSize(ui.freeByteCount))
            else -> null
        }
        if (wrong != null) Wrong(wrong)
        else if (placed) KitNote(stringResource(R.string.takeout_needs, storageSize(ui.needByteCount), storageSize(ui.freeByteCount)))
        if (uncounted) KitButton(KitAction(stringResource(R.string.try_again), enabled = !busy, onClick = actions::measure), KitWeight.Text)
        if (word != null) WordField(word, enabled = !busy)
        // the folder is picked each time, so that a copy is never written where the person doesn't expect it
        KitButton(
            KitAction(
                stringResource(R.string.takeout_begin),
                enabled = ui.stateId == Sdk.SidecarTakeoutStateReady && !busy && word?.typed?.text?.isBlank() != true,
            ) { actions.pick(word?.typed?.text.orEmpty()) },
            KitWeight.Primary, fill = true, busy = busy,
        )
    }
}

private fun KitColumnScope.running(ui: TakeoutUi, words: TakeoutWords, actions: TakeoutActions) {
    block("running") {
        val part = partWords[ui.runningPartId]?.let { stringResource(it) }
        val waits = ui.stateId == Sdk.SidecarTakeoutStateWaiting
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            KitProgressLines(
                if (ui.totalByteCount <= 0) KitProgress.Indefinite else KitProgress.Filled(KitPart((ui.doneByteCount.toDouble() / ui.totalByteCount).toFloat())),
                if (waits) KitDot.Idle else KitDot.Working,
                progressLine(ui),
                activity = when {
                    waits -> stringResource(R.string.takeout_waiting)
                    part != null -> stringResource(R.string.takeout_running, part)
                    else -> null
                },
            )
            if (ui.canCancel || ui.actId == ACT_CANCEL) {
                KitButton(KitAction(stringResource(R.string.cancel), enabled = ui.canCancel, onClick = actions::cancel), KitWeight.Text, busy = ui.actId == ACT_CANCEL)
            }
        }
    }
    note(words.open, "open")
}

/** What is there stays, and going on copies the rest. A folder that isn't to be had any more can be shown to the app again. */
@Composable
private fun Stopped(ui: TakeoutUi, press: TakeoutPress, word: TakeoutWord?, actions: TakeoutActions) {
    val busy = press.busy || ui.actId.isNotEmpty()
    val typed = word?.typed?.text.orEmpty()
    val asked = word != null && typed.isBlank()
    val shows = press.placeGone || ui.errorId in PLACE_ERRORS
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        KitNote(stringResource(R.string.takeout_stopped))
        KitNote(stringResource(R.string.takeout_stopped_line))
        when {
            press.refused -> Wrong(stringResource(R.string.takeout_error_unlock))
            ui.errorId.isNotEmpty() -> Wrong(stringResource(takeoutError(ui.errorId)))
            press.placeGone -> Wrong(stringResource(R.string.takeout_error_folder_gone))
        }
        val startOver = KitAction(stringResource(R.string.takeout_start_over), enabled = !busy, onClick = actions::startOver)
        if (!ui.canGoOn && !busy) {
            KitButton(startOver, KitWeight.Primary, fill = true)
        } else {
            if (word != null) WordField(word, enabled = !busy)
            KitButtonPair(
                secondary = { KitButton(startOver, KitWeight.Secondary, fill = true) },
                primary = {
                    KitButton(
                        KitAction(stringResource(R.string.takeout_go_on), enabled = ui.canGoOn && !busy && !asked) { actions.goOn(typed) },
                        KitWeight.Primary, fill = true, busy = busy,
                    )
                },
            )
            if (shows) KitButton(KitAction(stringResource(R.string.storage_export_choose), enabled = !busy && !asked) { actions.pickAgain(typed) }, KitWeight.Text)
        }
    }
}

/** That the copy is there, or that it is there and not whole. */
@Composable
private fun Ended(ui: TakeoutUi) {
    val whole = ui.missingCount <= 0
    KitNote(
        stringResource(if (whole) R.string.takeout_done else R.string.takeout_missing_done),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        if (whole) KitTone.Good else KitTone.Caution,
    )
}

@Composable
private fun Done(ui: TakeoutUi, press: TakeoutPress, actions: TakeoutActions) {
    val context = LocalContext.current
    val done = ui.done
    // a phone may have no app that shows a folder
    var opens by remember { mutableStateOf(true) }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        if (done != null) {
            KitNote(stringResource(R.string.takeout_done_line, storageSize(done.byteCount)))
            if (done.placeName.isNotEmpty()) KitNote(pageName(done.placeName))
            if (0 < done.unreadCount) KitNote(leftLine(TakeoutLeft(Sdk.SidecarTakeoutLeftUnread, done.unreadCount)), tone = KitTone.Caution)
        }
        ui.partByteCount.takeIf { 0 < it }?.let { KitNote(stringResource(R.string.takeout_parts, storageSize(it))) }
        KitButtonPair(
            secondary = { KitButton(KitAction(stringResource(R.string.done), onClick = actions::closeDone), KitWeight.Secondary, fill = true) },
            primary = {
                if (opens && press.place.isNotEmpty()) {
                    KitButton(KitAction(stringResource(R.string.takeout_open_folder)) { opens = openFolder(context, press.place) }, KitWeight.Primary, fill = true)
                }
            },
        )
    }
}

@Composable
private fun Wrong(words: String) = KitNote(words, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, KitTone.Danger)

/** The phone's own prompt, once for each start. */
@Composable
private fun AskToUnlock(number: Long, actions: TakeoutActions) {
    val context = LocalContext.current
    val title = stringResource(R.string.takeout_title)
    LaunchedEffect(number) { actions.unlocked(number, BittensorDeviceAuthenticator.authenticate(context, title)) }
}

/** The folder's name, as the phone shows it, "" where its app says none. */
internal fun folderName(resolver: ContentResolver, tree: Uri): String = runCatching {
    val folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    resolver.query(folder, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(it.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)) else null
    }
}.getOrNull().orEmpty()

/** Shows the folder in the phone's own files app. False where there is none that does. */
private fun openFolder(context: Context, place: String): Boolean = runCatching {
    val tree = Uri.parse(place)
    val folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(folder, Document.MIME_TYPE_DIR))
}.isSuccess

@Composable
private fun sizeOf(byteCount: Long, about: Boolean): String =
    if (about) stringResource(R.string.takeout_size_about, storageSize(byteCount)) else storageSize(byteCount)

@Composable
private fun progressLine(ui: TakeoutUi): String = stringResource(R.string.takeout_progress, storageSize(ui.doneByteCount), storageSize(ui.totalByteCount))

/** The line of the row that leads here. */
@Composable
internal fun takeoutLine(ui: TakeoutUi?): String = when {
    ui?.stateId == Sdk.SidecarTakeoutStateRunning || ui?.stateId == Sdk.SidecarTakeoutStateWaiting -> progressLine(ui)
    ui?.stateId == Sdk.SidecarTakeoutStateStopped -> stringResource(R.string.takeout_stopped)
    // of one that isn't whole the page says so, with what it goes without
    ui?.stateId == Sdk.SidecarTakeoutStateDone -> stringResource(if (0 < ui.missingCount) R.string.takeout_row_line else R.string.takeout_done)
    ui?.readOnly == true -> stringResource(R.string.takeout_plan_ended)
    else -> stringResource(R.string.takeout_row_line)
}

private const val ACT_CANCEL = "cancel"

// the page is about a copy, not about what a new one would hold
private val copyStates = setOf(Sdk.SidecarTakeoutStateRunning, Sdk.SidecarTakeoutStateWaiting, Sdk.SidecarTakeoutStateStopped, Sdk.SidecarTakeoutStateDone)

// the folder has to be shown to the app again
private val PLACE_ERRORS = setOf(Sdk.SidecarTakeoutErrorFolder, Sdk.SidecarTakeoutErrorFolderGone, Sdk.SidecarTakeoutErrorFolderOther)

private val partWords = mapOf(
    Sdk.SidecarTakeoutPartFiles to R.string.takeout_part_files,
    Sdk.SidecarTakeoutPartRepositories to R.string.takeout_part_repositories,
    Sdk.SidecarTakeoutPartMail to R.string.takeout_part_mail,
    Sdk.SidecarTakeoutPartLogins to R.string.takeout_part_logins,
    Sdk.SidecarTakeoutPartSessions to R.string.takeout_part_sessions,
    Sdk.SidecarTakeoutPartPrograms to R.string.takeout_part_programs,
    Sdk.SidecarTakeoutPartSettings to R.string.takeout_part_settings,
)

// what this app has words for
private val leftIds = setOf(
    Sdk.SidecarTakeoutLeftOldVersions, Sdk.SidecarTakeoutLeftElsewhere, Sdk.SidecarTakeoutLeftMailElsewhere, Sdk.SidecarTakeoutLeftCalendars,
    Sdk.SidecarTakeoutLeftPasskeys, Sdk.SidecarTakeoutLeftLogins, Sdk.SidecarTakeoutLeftLoginsHere, Sdk.SidecarTakeoutLeftTeam,
    Sdk.SidecarTakeoutLeftTeamClosed, Sdk.SidecarTakeoutLeftGroups, Sdk.SidecarTakeoutLeftMembers, Sdk.SidecarTakeoutLeftDrafts,
    Sdk.SidecarTakeoutLeftUnread,
)

@Composable
private fun leftLine(left: TakeoutLeft): String {
    val count = left.count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return when (left.id) {
        Sdk.SidecarTakeoutLeftOldVersions -> pluralStringResource(R.plurals.takeout_left_old_versions, count, count)
        Sdk.SidecarTakeoutLeftElsewhere -> pluralStringResource(R.plurals.takeout_left_elsewhere, count, count)
        Sdk.SidecarTakeoutLeftMailElsewhere -> stringResource(R.string.takeout_left_mail_elsewhere)
        Sdk.SidecarTakeoutLeftCalendars -> stringResource(R.string.takeout_left_calendars)
        Sdk.SidecarTakeoutLeftPasskeys -> stringResource(R.string.takeout_left_passkeys)
        Sdk.SidecarTakeoutLeftLogins -> stringResource(R.string.takeout_left_logins)
        Sdk.SidecarTakeoutLeftLoginsHere -> stringResource(R.string.takeout_left_logins_here)
        Sdk.SidecarTakeoutLeftTeam -> pluralStringResource(R.plurals.takeout_left_team, count, count)
        Sdk.SidecarTakeoutLeftTeamClosed -> pluralStringResource(R.plurals.takeout_left_team_closed, count, count)
        Sdk.SidecarTakeoutLeftGroups -> pluralStringResource(R.plurals.takeout_left_groups, count, count)
        Sdk.SidecarTakeoutLeftMembers -> pluralStringResource(R.plurals.takeout_left_members, count, count)
        Sdk.SidecarTakeoutLeftDrafts -> pluralStringResource(R.plurals.takeout_left_drafts, count, count)
        else -> pluralStringResource(R.plurals.takeout_left_unread, count, count)
    }
}

/** Why it doesn't begin or go on. One that this app doesn't know stopped it. */
@StringRes
internal fun takeoutError(id: String): Int = when (id) {
    Sdk.SidecarTakeoutErrorFolder -> R.string.takeout_error_folder
    Sdk.SidecarTakeoutErrorFolderGone -> R.string.takeout_error_folder_gone
    Sdk.SidecarTakeoutErrorFolderOther -> R.string.takeout_error_folder_other
    Sdk.SidecarTakeoutErrorNoRoom -> R.string.takeout_error_no_room
    Sdk.SidecarTakeoutErrorNetwork -> R.string.takeout_error_network
    Sdk.SidecarTakeoutErrorLocked -> R.string.takeout_error_locked
    Sdk.SidecarTakeoutErrorBusy -> R.string.takeout_error_busy
    Sdk.SidecarTakeoutErrorTyped -> R.string.takeout_error_typed
    Sdk.SidecarTakeoutErrorUnlock -> R.string.takeout_error_unlock
    Sdk.SidecarTakeoutErrorPersonOnly -> R.string.takeout_error_person_only
    Sdk.SidecarTakeoutErrorUnavailable -> R.string.takeout_error_unavailable
    else -> R.string.takeout_error_failed
}
