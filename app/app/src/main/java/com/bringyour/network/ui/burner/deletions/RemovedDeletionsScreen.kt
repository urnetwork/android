package com.bringyour.network.ui.burner.deletions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.wallet.BittensorDeviceAuthenticator
import com.bringyour.sdk.Sdk

/**
 * "Deletions to check" (D-UI-102): logins and mail that devices deleted before the person removed them. Nobody can tell
 * whether the person wanted that, so nothing of it is gone, and they are asked once for each device.
 */
@Composable
internal fun RemovedDeletionsScreen(viewModel: RemovedDeletionsViewModel, onBack: () -> Unit) {
    val page = viewModel.deletions
    val host by viewModel.hostState.collectAsState()
    val ui = page.shown()
    val actions = remember(viewModel) {
        object : RemovedDeletionsActions {
            override fun refresh() {
                page.controller?.refresh()
            }

            override fun delete(shown: RemovedDeletion) {
                page.controller?.delete(shown.key, shown.review)
            }

            override fun keep(shown: RemovedDeletion) {
                page.controller?.keep(shown.key, shown.review)
            }

            override fun dismissNotice() {
                page.controller?.dismissNotice()
            }
        }
    }
    // the device's own prompt, as for showing a password, and its answer to the controller that asked
    val context = LocalContext.current
    val asked = page.controller
    val number = ui?.unlockNumber ?: 0
    val prompt = stringResource(R.string.removed_deletions_delete_title)
    LaunchedEffect(asked, number) {
        if (asked != null && number != 0L) asked.unlocked(number, BittensorDeviceAuthenticator.authenticate(context, prompt))
    }
    RemovedDeletionsFrame(ui, host, actions, onBack)
}

/** The page drawn from state alone. */
@Composable
internal fun RemovedDeletionsFrame(ui: RemovedDeletionsUi?, host: SidecarHostState, actions: RemovedDeletionsActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(read, host, empty = "", failed = stringResource(R.string.removed_deletions_failed))
    val intro = stringResource(R.string.removed_deletions_intro)
    val notice = ui?.let { removedDeletionsNotice(it) }
    val done = read.shown.body == KitBody.Empty
    // all of it is answered, and what came of the last is read: nothing is left here
    val leave by rememberUpdatedState(onBack)
    LaunchedEffect(done, notice == null) { if (done && notice == null) leave() }
    var asks by remember { mutableStateOf<RemovedDeletion?>(null) }
    val names = ui?.rows.orEmpty().associate { it.key to deviceTitle(it) }
    KitScreen(title = stringResource(R.string.removed_deletions_title), onBack = onBack) {
        KitColumn {
            notice?.let { line ->
                block("notice") {
                    KitMessage(line, action = KitAction(stringResource(R.string.close), onClick = actions::dismissNotice), inCard = true)
                }
            }
            if (!done) {
                val rows = ui?.rows.orEmpty()
                read(read.shown, words, onRetry = actions::refresh) {
                    if (rows.isNotEmpty()) note(intro, key = "intro")
                    for (row in rows) {
                        title(names.getValue(row.key), key = "device:" + row.key)
                        group("holds:" + row.key) { DeletedThings(row) }
                        block("answer:" + row.key) { Answers(ui ?: return@block, row, onDelete = { asks = row }, onKeep = { actions.keep(row) }) }
                    }
                }
            }
        }
    }
    // what the person was asked about, as it was shown to them then: the sdk refuses it where that has changed
    val question = asks
    if (question != null && ui?.rows.orEmpty().any { it.key == question.key }) {
        KitConfirm(
            title = stringResource(R.string.removed_deletions_delete_title),
            body = stringResource(R.string.removed_deletions_delete_body),
            confirm = KitAction(stringResource(R.string.removed_deletions_delete), danger = true) {
                asks = null
                actions.delete(question)
            },
            onDismiss = { asks = null },
        )
    } else if (question != null) {
        LaunchedEffect(question) { asks = null }
    }
}

@Composable
private fun DeletedThings(row: RemovedDeletion) {
    if (0 < row.loginCount) {
        val more = (row.loginCount - row.loginNames.size).toInt()
        val lines = row.loginNames.map { pageName(it) } +
            listOfNotNull(if (row.loginNames.isEmpty() || more <= 0) null else pluralStringResource(R.plurals.bridge_holds_more, more, more))
        KitRow(
            title = stringResource(R.string.burner_logins),
            supporting = lines.joinToString("\n").ifEmpty { null },
            supportingLines = KIT_WHOLE,
            end = KitEnd.Value(kitCount(row.loginCount)),
        )
    }
    if (0 < row.messageCount) KitRow(title = stringResource(R.string.programs_count_messages), end = KitEnd.Value(kitCount(row.messageCount)))
}

/** Two answers of one weight, and none chosen ahead. Neither can be given while one is being done. */
@Composable
private fun Answers(ui: RemovedDeletionsUi, row: RemovedDeletion, onDelete: () -> Unit, onKeep: () -> Unit) {
    val free = ui.actId.isEmpty() && ui.unlockNumber == 0L
    val here = ui.actKey == row.key
    KitButtonPair(
        secondary = {
            KitButton(
                KitAction(stringResource(R.string.removed_deletions_keep), enabled = free, onClick = onKeep), KitWeight.Secondary, fill = true,
                busy = here && ui.actId == Sdk.SidecarRemovedDeletionsActKeep,
            )
        },
        primary = {
            KitButton(
                KitAction(stringResource(R.string.removed_deletions_delete), enabled = free, onClick = onDelete), KitWeight.Secondary, fill = true,
                busy = here && ui.actId == Sdk.SidecarRemovedDeletionsActDelete,
            )
        },
    )
}

@Composable
private fun deviceTitle(row: RemovedDeletion): String =
    if (row.deviceName.isEmpty()) kitFacts(stringResource(R.string.remote_harnesses_unnamed), row.shortId).orEmpty() else pageName(row.deviceName)

// the person knows: they left the prompt, or it was left standing
private val quietUnlocks = setOf(Sdk.SidecarUnlockDeclined, Sdk.SidecarUnlockEnded, Sdk.SidecarUnlockTimedOut)

/** What became of the last answer, null where there is nothing to say. Of an unlock that the person left nothing is said. */
@Composable
internal fun removedDeletionsNotice(ui: RemovedDeletionsUi): String? = when (ui.noticeId) {
    Sdk.SidecarRemovedDeletionsNoticeNone -> null
    Sdk.SidecarRemovedDeletionsNoticeDeleted -> stringResource(R.string.removed_deletions_deleted)
    Sdk.SidecarRemovedDeletionsNoticeDeletedPart -> stringResource(R.string.removed_deletions_deleted_part)
    Sdk.SidecarRemovedDeletionsNoticeKept -> stringResource(R.string.removed_deletions_kept)
    Sdk.SidecarRemovedDeletionsNoticeChanged -> stringResource(R.string.removed_deletions_changed)
    Sdk.SidecarRemovedDeletionsNoticeCheck -> stringResource(R.string.connections_check)
    // the vault is this app's, so no other program's unlock can refuse here with words of its own
    else -> if (ui.noticeErrorId in quietUnlocks) null else stringResource(R.string.connections_refused)
}

/**
 * The way to the page, where there is something to check: Other devices, and Burner's home, which has the logins and the mail.
 * With [tellsFailed] it also stands there when that couldn't be read.
 */
internal fun KitColumnScope.removedDeletionsRow(ui: RemovedDeletionsUi?, tellsFailed: Boolean = false, onOpen: () -> Unit) {
    val body = ui?.read?.shown?.body ?: return
    val failed = tellsFailed && body == KitBody.Failed
    if (!failed && (body != KitBody.Content || ui.rows.isEmpty())) return
    group("removed-deletions") {
        KitRow(
            title = stringResource(R.string.removed_deletions_title),
            titleLines = KIT_WHOLE,
            supporting = if (failed) stringResource(R.string.removed_deletions_failed) else null,
            end = KitEnd.Go(if (failed) null else kitCount(ui.rows.size)),
            onClick = onOpen,
        )
    }
}
