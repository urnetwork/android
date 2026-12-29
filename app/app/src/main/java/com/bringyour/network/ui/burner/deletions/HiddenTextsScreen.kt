package com.bringyour.network.ui.burner.deletions

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.storageWords
import com.bringyour.sdk.Sdk

/**
 * "Erased conversations to check" (D-UI-102): what devices that the person removed had erased of the conversations.
 * Nobody can tell whether the person wanted that, so it is hidden and not gone, and they are asked once for each device.
 */
@Composable
internal fun HiddenTextsScreen(viewModel: HiddenTextsViewModel, onBack: () -> Unit) {
    val page = viewModel.texts
    val host by viewModel.hostState.collectAsState()
    val actions = remember(viewModel) { hiddenTextsActions { page.controller } }
    HiddenTextsFrame(page.shown(), host, actions, onBack)
}

/** The page drawn from state alone. */
@Composable
internal fun HiddenTextsFrame(ui: HiddenTextsUi?, host: SidecarHostState, actions: HiddenTextsActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(read, host, empty = "", failed = stringResource(R.string.hidden_texts_failed))
    val intro = stringResource(R.string.hidden_texts_intro)
    val notice = ui?.let { hiddenTextsNotice(it) }
    val done = read.shown.body == KitBody.Empty
    // all of it is answered, and what came of the last is read: nothing is left here
    val leave by rememberUpdatedState(onBack)
    LaunchedEffect(done, notice == null) { if (done && notice == null) leave() }
    var asks by remember { mutableStateOf<HiddenText?>(null) }
    val rows = ui?.rows.orEmpty()
    val names = rows.associate { it.key to hiddenTextDevice(it) }
    val lines = rows.associate { it.key to hiddenTextLine(it) }
    KitScreen(title = stringResource(R.string.hidden_texts_title), onBack = onBack) {
        KitColumn {
            notice?.let { line ->
                block("notice") {
                    KitMessage(line, action = KitAction(stringResource(R.string.close), onClick = actions::dismissNotice), inCard = true)
                }
            }
            if (!done) {
                read(read.shown, words, onRetry = actions::refresh) {
                    if (ui != null && rows.isNotEmpty()) note(intro, key = "intro")
                    for (row in rows) {
                        title(names.getValue(row.key), key = "device:" + row.key)
                        note(lines.getValue(row.key), key = "holds:" + row.key)
                        block("answer:" + row.key) {
                            HiddenTextAnswers(ui ?: return@block, row, onErase = { asks = row }, onShow = { actions.showAgain(row) })
                        }
                    }
                }
            }
        }
    }
    EraseQuestion(asks, rows, actions) { asks = null }
}

/** One hidden message's sheet, over the thread. It closes once the answer is done. */
@Composable
internal fun HiddenTextSheet(entryIds: String, onClose: () -> Unit, viewModel: HiddenTextViewModel = hiltViewModel()) {
    DisposableEffect(viewModel, entryIds) {
        viewModel.open(entryIds)
        onDispose { viewModel.close() }
    }
    val ui = viewModel.page?.shown() ?: return
    val notice = hiddenTextsNotice(ui)
    // answered, here or elsewhere
    val done = ui.answered || ui.read.shown.body == KitBody.Empty && notice == null
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(done) { if (done) close() }
    KitSheet(title = stringResource(R.string.hidden_texts_title), onDismiss = onClose) {
        HiddenTextSheetContent(ui, viewModel.actions)
    }
}

/** The sheet's inside, drawn from state alone. */
@Composable
internal fun ColumnScope.HiddenTextSheetContent(ui: HiddenTextsUi, actions: HiddenTextsActions) {
    var asks by remember { mutableStateOf<HiddenText?>(null) }
    hiddenTextsNotice(ui)?.let {
        KitMessage(it, action = KitAction(stringResource(R.string.close), onClick = actions::dismissNotice), inCard = true)
    }
    when (ui.read.shown.body) {
        KitBody.Skeleton -> KitSkeleton(2)
        KitBody.Empty -> Unit
        KitBody.Content -> {
            KitNote(stringResource(R.string.hidden_texts_intro))
            for (row in ui.rows) {
                KitSectionTitle(hiddenTextDevice(row))
                if (!ui.oneMessage) KitNote(hiddenTextLine(row))
                HiddenTextAnswers(ui, row, onErase = { asks = row }, onShow = { actions.showAgain(row) })
            }
        }
        else -> KitMessage(
            stringResource(R.string.hidden_texts_failed),
            action = KitAction(stringResource(R.string.try_again), onClick = actions::refresh),
            inCard = true,
        )
    }
    EraseQuestion(asks, ui.rows, actions) { asks = null }
}

/** Asks before it is erased for good, about what the person was shown as they pressed: the sdk refuses it where that changed. */
@Composable
private fun EraseQuestion(asks: HiddenText?, rows: List<HiddenText>, actions: HiddenTextsActions, onDone: () -> Unit) {
    if (asks == null) return
    if (rows.none { it.key == asks.key }) {
        LaunchedEffect(asks) { onDone() }
        return
    }
    KitConfirm(
        title = stringResource(R.string.hidden_texts_erase_title),
        body = stringResource(R.string.hidden_texts_erase_body),
        confirm = KitAction(stringResource(R.string.hidden_texts_erase), danger = true) {
            onDone()
            actions.keepErased(asks)
        },
        onDismiss = onDone,
    )
}

/** Two answers of one weight, and none chosen ahead. Neither can be given while one is being done. */
@Composable
private fun HiddenTextAnswers(ui: HiddenTextsUi, row: HiddenText, onErase: () -> Unit, onShow: () -> Unit) {
    val free = ui.actId.isEmpty()
    val here = ui.actKey == row.key
    val keep: @Composable () -> Unit = {
        KitButton(
            KitAction(
                stringResource(if (ui.oneMessage) R.string.hidden_texts_keep_erased_one else R.string.hidden_texts_keep_erased),
                enabled = free, onClick = onErase,
            ),
            KitWeight.Secondary, fill = true, busy = here && ui.actId == Sdk.SidecarHiddenTextsActErase,
        )
    }
    if (ui.canShow) {
        KitButtonPair(
            secondary = keep,
            primary = {
                KitButton(
                    KitAction(
                        stringResource(if (ui.oneMessage) R.string.hidden_texts_show_one else R.string.hidden_texts_show),
                        enabled = free, onClick = onShow,
                    ),
                    KitWeight.Secondary, fill = true, busy = here && ui.actId == Sdk.SidecarHiddenTextsActShow,
                )
            },
        )
    } else {
        keep()
        KitNote(stringResource(R.string.hidden_texts_other_device))
    }
}

@Composable
private fun hiddenTextDevice(row: HiddenText): String =
    if (row.deviceName.isEmpty()) kitFacts(stringResource(R.string.remote_harnesses_unnamed), row.shortId).orEmpty() else pageName(row.deviceName)

@Composable
private fun hiddenTextLine(row: HiddenText): String = if (0 < row.conversationCount) {
    pluralStringResource(R.plurals.hidden_texts_conversations, row.conversationCount, row.conversationCount)
} else {
    stringResource(R.string.hidden_texts_notes)
}

/** What became of the last answer, null where there is nothing to say. */
@Composable
internal fun hiddenTextsNotice(ui: HiddenTextsUi): String? = when (ui.noticeId) {
    Sdk.SidecarHiddenTextsNoticeNone -> null
    Sdk.SidecarHiddenTextsNoticeErased -> stringResource(R.string.hidden_texts_erased)
    Sdk.SidecarHiddenTextsNoticeShown -> stringResource(R.string.hidden_texts_shown)
    Sdk.SidecarHiddenTextsNoticeShownLater -> stringResource(R.string.hidden_texts_shown_later)
    Sdk.SidecarHiddenTextsNoticeChanged -> stringResource(R.string.hidden_texts_changed)
    Sdk.SidecarHiddenTextsNoticeCheck -> stringResource(R.string.connections_check)
    else -> when (ui.noticeErrorId) {
        Sdk.SidecarHiddenTextsErrorDevice -> stringResource(R.string.hidden_texts_other_device)
        Sdk.SidecarHiddenTextsErrorNotAdmin -> stringResource(R.string.record_erase_error_not_admin)
        Sdk.SidecarHiddenTextsErrorNotConfirmed -> stringResource(R.string.record_erase_error_not_confirmed)
        else -> storageWords(ui.noticeErrorId) ?: stringResource(R.string.connections_refused)
    }
}

/**
 * The way to the page, where there is something to check: Other devices, and the list of sessions. With [onRetry], which
 * Other devices has, it also stands there when that couldn't be read.
 */
internal fun KitColumnScope.hiddenTextsRow(ui: HiddenTextsUi?, onRetry: (() -> Unit)? = null, onOpen: () -> Unit) {
    val body = ui?.read?.shown?.body ?: return
    val failed = onRetry != null && body == KitBody.Failed
    if (!failed && (body != KitBody.Content || ui.rows.isEmpty())) return
    group("hidden-texts") {
        KitRow(
            title = stringResource(R.string.hidden_texts_title),
            titleLines = KIT_WHOLE,
            supporting = if (failed) stringResource(R.string.hidden_texts_failed) else null,
            end = if (failed) KitEnd.Act(KitAction(stringResource(R.string.try_again), onClick = onRetry!!)) else KitEnd.Go(kitCount(ui.rows.size)),
            onClick = if (failed) null else onOpen,
        )
    }
}

/** What a thread's hidden message calls for its sheet with its entries' ids; the sheet is drawn here while one is asked about. */
@Composable
internal fun rememberHiddenTextReview(): (String) -> Unit {
    var entryIds by rememberSaveable { mutableStateOf("") }
    if (entryIds.isNotEmpty()) HiddenTextSheet(entryIds, onClose = { entryIds = "" })
    return remember { { ids: String -> entryIds = ids } }
}
