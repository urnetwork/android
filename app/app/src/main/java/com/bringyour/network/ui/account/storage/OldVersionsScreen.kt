package com.bringyour.network.ui.account.storage

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitStaleLine
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/** ST19, old versions of files: what each place holds of them, and deleting those of one file or folder after a check. */
@Composable
internal fun OldVersionsScreen(viewModel: OldVersionsViewModel, onBack: () -> Unit) {
    val page = viewModel.versions
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel) {
        object : OldVersionsActions {
            private val controller get() = page.controller

            override fun refresh() = controller?.refresh() ?: Unit
            override fun openPlace(key: String) = controller?.openPlace(key) ?: Unit
            override fun closePlace() = controller?.closePlace() ?: Unit
            override fun openFolder(path: String) = controller?.openFolder(path) ?: Unit
            override fun showMore() = controller?.showMore() ?: Unit
            override fun choose(path: String, isFolder: Boolean) = controller?.choose(path, isFolder) ?: Unit
            override fun clearChoice() = controller?.clearChoice() ?: Unit
            override fun setWhen(whenId: String) = controller?.setWhen(whenId) ?: Unit
            override fun canDelete(checkKey: String, typedName: String, typedWord: String) =
                controller?.canDelete(checkKey, typedName, typedWord) == true

            override fun delete(checkKey: String, typedName: String, typedWord: String) =
                controller?.delete(checkKey, typedName, typedWord) ?: Unit

            override fun clearDone() = controller?.clearDone() ?: Unit
            override fun stopDeletion(key: String) = controller?.stopDeletion(key) ?: Unit
        }
    }
    OldVersionsFrame(page.shown(), host, actions, onBack)
}

/** The page in its frame, drawn from state alone. */
@Composable
internal fun OldVersionsFrame(ui: OldVersionsUi?, host: SidecarHostState, actions: OldVersionsActions, onBack: () -> Unit) {
    var stopping by rememberSaveable { mutableStateOf("") }
    val folder = ui?.folder
    val choice = ui?.choice
    // one folder up, and from the top of a place to the places
    val up = when {
        folder == null -> null
        folder.path.isEmpty() -> actions::closePlace
        else -> ({ actions.openFolder(folder.parentPath) })
    }
    BackHandler(enabled = up != null) { up?.invoke() }
    KitPanes(
        detail = if (choice == null) null else ({ CheckPane(choice, actions) }),
        onCloseDetail = actions::clearChoice,
        list = {
            if (ui != null && folder != null) {
                FolderPage(ui, folder, host, actions, onBack = up ?: onBack) { stopping = it }
            } else {
                PlacesPage(ui, host, actions, onBack)
            }
        },
    )
    ui?.deletions?.firstOrNull { it.key == stopping && it.canStop }?.let { deletion ->
        KitConfirm(
            title = stringResource(R.string.old_versions_stop_title),
            body = stringResource(R.string.old_versions_stop_line),
            confirm = KitAction(stringResource(R.string.old_versions_stop_yes), enabled = !deletion.stopping) {
                stopping = ""
                actions.stopDeletion(deletion.key)
            },
            onDismiss = { stopping = "" },
        )
    }
}

@Composable
private fun PlacesPage(ui: OldVersionsUi?, host: SidecarHostState, actions: OldVersionsActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(read, host, empty = stringResource(R.string.old_versions_none), failed = stringResource(oldVersionsError(read.errorId)))
    val intro = stringResource(R.string.old_versions_intro)
    val unread = stringResource(R.string.old_versions_places_unread)
    val git = if (ui?.hasGit == true) stringResource(R.string.old_versions_git) else null
    val locked = stringResource(R.string.old_versions_locked)
    KitScreen(title = stringResource(R.string.old_versions_title), onBack = onBack) {
        KitColumn {
            note(intro, "intro")
            if (ui?.placesUnread == true) block("unread") { KitStaleLine(unread, onRetry = actions::refresh) }
            read(read.shown, words, onRetry = actions::refresh) {
                rows(ui?.places.orEmpty(), { it.key }) { place ->
                    KitRow(
                        placeName(place),
                        titleLines = KIT_WHOLE,
                        supporting = if (place.locked) locked else null,
                        end = KitEnd.Go(),
                        onClick = { actions.openPlace(place.key) },
                    )
                }
            }
            if (git != null) note(git, "git")
        }
    }
}

@Composable
private fun placeName(place: OldVersionsPlace): String =
    if (place.name.isBlank()) stringResource(R.string.old_versions_unnamed, pageAddress(place.shortId)) else pageName(place.name)

@Composable
private fun FolderPage(
    ui: OldVersionsUi,
    folder: OldVersionsFolder,
    host: SidecarHostState,
    actions: OldVersionsActions,
    onBack: () -> Unit,
    onStop: (String) -> Unit,
) {
    val words = pageWords(
        folder.read, host, empty = stringResource(R.string.old_versions_empty), failed = stringResource(oldVersionsError(folder.read.errorId)),
    )
    val counting = stringResource(R.string.old_versions_counting)
    val locked = stringResource(R.string.old_versions_locked)
    val uncounted = stringResource(R.string.old_versions_uncounted)
    val total = if (0 < folder.byteCount) stringResource(R.string.old_versions_total, storageSize(folder.byteCount)) else null
    val more = stringResource(R.string.bot_run_show_more)
    val deletions = stringResource(R.string.old_versions_deletions)
    val deletionsUnread = stringResource(R.string.old_versions_deletions_unread)
    KitScreen(title = if (folder.path.isEmpty()) placeName(folder.place) else pageName(folder.path.substringAfterLast('/')), onBack = onBack) {
        KitColumn {
            ui.done?.let { done -> block("done") { DoneMessage(done, actions::clearDone) } }
            if (folder.place.locked) note(locked, "locked", KitTone.Caution)
            if (folder.read.isLoading) {
                note(counting, "counting")
                block("rows:loading") { KitSkeleton(4) }
            } else {
                read(folder.read.shown, words, onRetry = actions::refresh, key = "rows") {
                    if (!folder.counted) note(uncounted, "uncounted")
                    if (total != null) note(total, "total")
                    rows(folder.rows, { "row:" + it.path }) { row -> FolderRow(row, ui.choice?.path == row.path, folder.place.locked, actions) }
                    if (folder.hasMore) block("more") { KitButton(KitAction(more, onClick = actions::showMore), KitWeight.Text) }
                }
            }
            if (ui.deletions.isNotEmpty()) {
                title(deletions, "deletions")
                rows(ui.deletions, { "deletion:" + it.key }) { DeletionRow(it) { onStop(it.key) } }
            }
            if (ui.deletionsUnread) block("deletions:unread") { KitStaleLine(deletionsUnread, onRetry = actions::refresh) }
        }
    }
}

/** A file or a folder of what is open. A folder opens, and what deleting would do is checked first in both. */
@Composable
private fun FolderRow(row: OldVersionsRow, selected: Boolean, locked: Boolean, actions: OldVersionsActions) {
    val name = pageName(row.name)
    val check = { actions.choose(row.path, row.isFolder) }
    KitRow(
        name,
        titleLines = KIT_WHOLE,
        supporting = kitFacts(
            if (row.versionCount == 0L) null else versionCount(row.versionCount),
            if (!row.isFolder || row.fileCount == 0L) null else fileCount(row.fileCount),
            if (row.byteCount == 0L) null else stringResource(R.string.old_versions_total, storageSize(row.byteCount)),
            if (row.removed) stringResource(R.string.old_versions_removed) else null,
            if (row.dropping) stringResource(R.string.old_versions_dropping) else null,
        ),
        end = when {
            !locked -> KitEnd.Menu(listOf(KitAction(stringResource(R.string.old_versions_delete), onClick = check)), name)
            row.isFolder -> KitEnd.Go()
            else -> KitEnd.None
        },
        selected = selected,
        onClick = when {
            row.isFolder -> ({ actions.openFolder(row.path) })
            locked -> null
            else -> check
        },
    )
}

@Composable
private fun versionCount(count: Long): String = plural(R.plurals.old_versions_count, count)

@Composable
private fun fileCount(count: Long): String = plural(R.plurals.old_versions_files, count)

@Composable
private fun plural(id: Int, count: Long): String {
    val shown = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return pluralStringResource(id, shown, shown)
}

@Composable
private fun DoneMessage(done: OldVersionsDone, onGotIt: () -> Unit) = KitMessage(
    listOfNotNull(
        pageAddress(done.path).takeIf { done.path.isNotEmpty() },
        if (done.now) stringResource(R.string.old_versions_done_now)
        else stringResource(R.string.old_versions_done_week, pageDate(done.runsAtMillis, time = true)),
        if (done.smallFilesStay) stringResource(R.string.old_versions_done_small) else null,
    ).joinToString("\n"),
    action = KitAction(stringResource(R.string.got_it), onClick = onGotIt),
    inCard = true,
)

/** A deletion of the open place, which may be another device's of the person. */
@Composable
private fun DeletionRow(deletion: OldVersionsDeletion, onStop: () -> Unit) {
    val stop = stringResource(R.string.old_versions_stop)
    KitRow(
        title = when (deletion.stateId) {
            Sdk.SidecarOldVersionsStatePending -> stringResource(R.string.old_versions_state_pending, pageDate(deletion.runsAtMillis, time = true))
            Sdk.SidecarOldVersionsStateRunning -> stringResource(R.string.old_versions_state_running)
            Sdk.SidecarOldVersionsStateDone -> stringResource(R.string.old_versions_state_done)
            Sdk.SidecarOldVersionsStateStopped -> stringResource(R.string.old_versions_state_stopped)
            Sdk.SidecarOldVersionsStateRefused -> stringResource(R.string.old_versions_state_refused)
            else -> stringResource(R.string.old_versions_state_unsure)
        },
        titleLines = KIT_WHOLE,
        supporting = (
            deletion.paths.map(::pageAddress) + listOfNotNull(
                if (deletion.morePathCount == 0L) null else plural(R.plurals.old_versions_more, deletion.morePathCount),
                if (deletion.freedByteCount == 0L) null else stringResource(R.string.old_versions_freed, storageSize(deletion.freedByteCount)),
                if (deletion.errorId.isEmpty()) null else stringResource(oldVersionsError(deletion.errorId)),
            )
            ).joinToString("\n").ifEmpty { null },
        end = when {
            deletion.stopping -> KitEnd.Busy(stop)
            deletion.canStop -> KitEnd.Act(KitAction(stop, onClick = onStop))
            else -> KitEnd.None
        },
    )
}

private val stayWords = mapOf(
    Sdk.SidecarOldVersionsStaySmallFiles to R.string.old_versions_stays_small_files,
    Sdk.SidecarOldVersionsStayFullCopies to R.string.old_versions_stays_full_copies,
    Sdk.SidecarOldVersionsStayMayFullCopies to R.string.old_versions_stays_may_full_copies,
    Sdk.SidecarOldVersionsStayOffline to R.string.old_versions_stays_offline_devices,
    Sdk.SidecarOldVersionsStayUndoCopies to R.string.old_versions_stays_undo_copies,
)

// a folder's files past this many are folded away
private const val FILES_SHOWN = 10

/**
 * What deleting the old versions of one file or folder does, and what stays.
 * The button is the last thing on it, so that everything it is for was passed
 * on the way. Nothing is chosen or filled in for the person.
 */
@Composable
private fun CheckPane(choice: OldVersionsChoice, actions: OldVersionsActions) {
    // what was typed is of one check alone, and is kept as it was typed
    var name by rememberSaveable(choice.checkKey, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var word by rememberSaveable(choice.checkKey, choice.whenId, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var allFiles by rememberSaveable(choice.checkKey) { mutableStateOf(false) }
    val checking = stringResource(R.string.old_versions_checking)
    val again = stringResource(R.string.compute_pay_check)
    val failed = listOfNotNull(
        if (choice.errorId.isEmpty()) null else stringResource(oldVersionsError(choice.errorId)),
        if (choice.partly) stringResource(R.string.old_versions_partly) else null,
    ).joinToString("\n").ifEmpty { null }
    val goes = checkGoes(choice)
    val filesTitle = fileCount(choice.files.size.toLong())
    val staysTitle = stringResource(R.string.old_versions_stays)
    val stays = checkStays(choice)
    val whenTitle = stringResource(R.string.old_versions_when)
    KitScreen(title = stringResource(R.string.old_versions_check_title), onBack = actions::clearChoice) {
        KitColumn {
            group("path") { KitRow(pageAddress(choice.path), titleLines = KIT_WHOLE, supporting = goes) }
            when {
                choice.checking -> {
                    note(checking, "checking")
                    block("checking:rows") { KitSkeleton(3) }
                }
                choice.checkKey.isEmpty() -> if (failed != null) {
                    block("failed") { KitMessage(failed, action = KitAction(again) { actions.choose(choice.path, choice.isFolder) }, inCard = true) }
                }
                else -> {
                    if (choice.isFolder) checkedFiles(choice.files, filesTitle, allFiles) { allFiles = !allFiles }
                    if (stays.isNotEmpty()) {
                        title(staysTitle, "stays")
                        group("stays:lines") { stays.forEach { KitRow(it, titleLines = KIT_WHOLE) } }
                    }
                    title(whenTitle, "when")
                    block("when:choice") { WhenChoice(choice, actions::setWhen) }
                    block("typed") {
                        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
                            Typed(stringResource(R.string.old_versions_type_name, pageAddress(choice.confirmName)), name, !choice.deleting) { name = it }
                            if (choice.confirmWord.isNotEmpty()) {
                                Typed(stringResource(R.string.old_versions_type_word, pageName(choice.confirmWord)), word, !choice.deleting) { word = it }
                            }
                        }
                    }
                    block("delete") { DeleteFoot(choice, failed, name.text, word.text, actions) }
                }
            }
        }
    }
}

/** What goes, under the file's or the folder's name. */
@Composable
private fun checkGoes(choice: OldVersionsChoice): String? {
    if (choice.checkKey.isEmpty()) return null
    val dates = if (choice.oldestAtMillis == 0L || choice.newestAtMillis == 0L) null else {
        stringResource(R.string.old_versions_check_dates, pageDate(choice.oldestAtMillis), pageDate(choice.newestAtMillis))
    }
    return listOfNotNull(
        kitFacts(versionCount(choice.versionCount), if (choice.isFolder) fileCount(choice.fileCount) else null),
        // no other device has these, so they are said here and never folded away
        if (choice.unsentCount <= 0L) null else plural(R.plurals.old_versions_unsent, choice.unsentCount),
        dates,
        if (choice.freedByteCount == 0L) stringResource(R.string.old_versions_frees_none)
        else stringResource(R.string.old_versions_frees, storageSize(choice.freedByteCount)),
    ).joinToString("\n")
}

/** What stays, in the order it came. One that this app has no words for is said at the button, which is off then. */
@Composable
private fun checkStays(choice: OldVersionsChoice): List<String> =
    choice.stayIds.mapNotNull { stayWords[it] }.map { stringResource(it) } + listOfNotNull(
        if (choice.sharedByteCount == 0L) null else stringResource(R.string.old_versions_shared, storageSize(choice.sharedByteCount)),
        if (choice.keptByteCount == 0L) null else stringResource(R.string.old_versions_kept, storageSize(choice.keptByteCount)),
    )

private fun KitColumnScope.checkedFiles(files: List<OldVersionsFile>, title: String, all: Boolean, onToggle: () -> Unit) {
    if (FILES_SHOWN < files.size) fold(title, all, "files", onToggle)
    if (files.size <= FILES_SHOWN || all) {
        rows(files, { "file:" + it.path }) {
            KitRow(
                pageAddress(it.path),
                titleLines = KIT_WHOLE,
                supporting = kitFacts(versionCount(it.versionCount), if (it.removed) stringResource(R.string.old_versions_removed) else null),
            )
        }
    }
}

@Composable
private fun WhenChoice(choice: OldVersionsChoice, onWhen: (String) -> Unit) = KitChoice(
    listOf(
        KitOption(Sdk.SidecarOldVersionsWhenWeek, stringResource(R.string.old_versions_when_week), enabled = !choice.deleting),
        KitOption(Sdk.SidecarOldVersionsWhenNow, stringResource(R.string.old_versions_when_now), enabled = !choice.deleting),
    ),
    choice.whenId,
    onWhen,
)

/** A field that takes what the person types, exactly: the keyboard changes and offers nothing. */
@Composable
private fun Typed(label: String, value: TextFieldValue, enabled: Boolean, onType: (TextFieldValue) -> Unit) = URTextInput(
    value = value,
    onValueChange = onType,
    label = label,
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
    enabled = enabled,
)

@Composable
private fun DeleteFoot(choice: OldVersionsChoice, failed: String?, name: String, word: String, actions: OldVersionsActions) {
    // what stays is said before the button: with a line that this app can't say there is none
    val said = choice.stayIds.all { it in stayWords }
    val can = remember(choice, name, word, actions) { said && !choice.deleting && actions.canDelete(choice.checkKey, name, word) }
    val why = if (said) failed else stringResource(R.string.old_versions_stays_unknown)
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        if (why != null) KitNote(why, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, KitTone.Danger)
        KitButtonPair(
            secondary = {
                KitButton(KitAction(stringResource(R.string.cancel), enabled = !choice.deleting, onClick = actions::clearChoice), KitWeight.Secondary, fill = true)
            },
            primary = {
                KitButton(
                    KitAction(stringResource(R.string.old_versions_delete), danger = true, enabled = can) { actions.delete(choice.checkKey, name, word) },
                    KitWeight.Primary, fill = true, busy = choice.deleting,
                )
            },
        )
    }
}

/** Why something wasn't done. One that this app doesn't know failed. */
@StringRes
internal fun oldVersionsError(id: String): Int = when (id) {
    Sdk.SidecarOldVersionsErrorChanged -> R.string.old_versions_error_changed
    Sdk.SidecarOldVersionsErrorGone -> R.string.old_versions_error_gone
    Sdk.SidecarOldVersionsErrorHolderOffline -> R.string.old_versions_error_holder_offline
    Sdk.SidecarOldVersionsErrorLimit -> R.string.old_versions_error_limit
    Sdk.SidecarOldVersionsErrorLocked -> R.string.old_versions_error_locked
    Sdk.SidecarOldVersionsErrorNotAllowed -> R.string.old_versions_error_not_allowed
    Sdk.SidecarOldVersionsErrorNothing -> R.string.old_versions_error_nothing
    Sdk.SidecarOldVersionsErrorStorageFull -> R.string.old_versions_error_storage_full
    Sdk.SidecarOldVersionsErrorTooLarge -> R.string.old_versions_error_too_large
    Sdk.SidecarOldVersionsErrorTooLate -> R.string.old_versions_error_too_late
    Sdk.SidecarOldVersionsErrorTyped -> R.string.old_versions_error_typed
    Sdk.SidecarOldVersionsErrorUnavailable -> R.string.old_versions_error_unavailable
    Sdk.SidecarOldVersionsErrorUnfollowed -> R.string.old_versions_error_unfollowed
    Sdk.SidecarOldVersionsErrorUnlock -> R.string.old_versions_error_unlock
    Sdk.SidecarOldVersionsErrorUnsure -> R.string.old_versions_error_unsure
    else -> R.string.old_versions_error_failed
}
