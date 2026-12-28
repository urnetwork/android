package com.bringyour.network.ui.account.filelinks

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.team.now
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.launch

/** The file links of this device, beside the Bridge's devices or over them. */
@Composable
internal fun FileLinksPage(links: FileLinksViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // a link is made of a file that the person picked here, and by their yes on the sheet: no intent and no agent leads to one
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { links.sheets.share(pickedToShare(context, uri)) }
    }
    val actions = remember(links, pick) {
        object : FileLinksActions {
            override fun refresh() {
                links.page.controller?.refresh()
            }

            override fun pick() {
                // a device can come without the system's dialog
                runCatching { pick.launch(arrayOf("*/*")) }
            }

            override fun open() = links.sheets.get()

            override fun end(id: String) {
                links.page.controller?.endLink(id)
            }
        }
    }
    FileLinksFrame(links.page.shown(), links.host.now(), actions, onBack)
    FileLinkSheets(links)
}

/** What can be done here, and the links that work now. */
@Composable
internal fun FileLinksFrame(ui: FileLinksUi?, host: SidecarHostState, actions: FileLinksActions, onBack: () -> Unit) {
    var ending by rememberSaveable { mutableStateOf("") }
    val read = ui?.read ?: pageReadOf(host)
    val words = pageWords(
        read, host,
        empty = stringResource(R.string.filelink_empty),
        failed = stringResource(R.string.load_failed),
    )
    val about = stringResource(R.string.filelink_row)
    KitScreen(title = stringResource(R.string.filelink_title), onBack = onBack) {
        KitColumn {
            note(about)
            group("make") {
                KitRow(stringResource(R.string.filelink_make), end = KitEnd.Go(), enabled = ui != null, onClick = actions::pick)
                KitRow(stringResource(R.string.filelink_open), end = KitEnd.Go(), enabled = ui != null, onClick = actions::open)
            }
            if (ui != null && ui.endErrorId.isNotEmpty()) block("error") { KitMessage(stringResource(fileLinkError(ui.endErrorId)), inCard = true) }
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 2, inCard = true) {
                rows(ui?.links.orEmpty(), { "link:" + it.id }) { link -> FileLinkRow(link) { ending = link.id } }
            }
        }
    }
    ui?.links?.firstOrNull { it.id == ending }?.let { link ->
        KitConfirm(
            title = stringResource(R.string.filelink_end_title),
            body = stringResource(R.string.filelink_end_line),
            confirm = KitAction(stringResource(R.string.filelink_end), danger = true, enabled = !link.ending) {
                ending = ""
                actions.end(link.id)
            },
            onDismiss = { ending = "" },
        )
    }
}

@Composable
private fun FileLinkRow(link: FileLinkUi, onEnd: () -> Unit) {
    val end = stringResource(R.string.filelink_end)
    KitRow(
        title = link.name,
        supporting = if (link.unread) stringResource(R.string.filelink_unread) else {
            kitFacts(
                fileLinkUses(link.useLeftCount),
                fileLinkUntil(link.endsAtMillis),
                if (link.serving) null else stringResource(R.string.filelink_waiting),
            )
        },
        end = if (link.ending) KitEnd.Busy(end) else KitEnd.Act(KitAction(end, danger = true, onClick = onEnd)),
    )
}

@Composable
internal fun fileLinkUses(leftCount: Long): String =
    if (leftCount < 0) stringResource(R.string.filelink_uses_any) else stringResource(R.string.filelink_left, leftCount)

@Composable
internal fun fileLinkUntil(endsAtMillis: Long): String? =
    if (endsAtMillis <= 0) null else stringResource(R.string.bot_thr_until, pageDate(endsAtMillis, time = true))

/** How long a link works beyond its own end. An Android device serves its links itself, while the app is open. */
internal fun fileLinkWhile(whileId: String): Int? =
    if (whileId == Sdk.SidecarFileLinkWhileAppOpen) R.string.filelink_while_app else null

internal fun fileLinkError(errorId: String): Int = when (errorId) {
    Sdk.SidecarFileLinkErrorOffline -> R.string.filelink_error_offline
    Sdk.SidecarFileLinkErrorFileChanged -> R.string.filelink_error_file_changed
    Sdk.SidecarFileLinkErrorNoFile -> R.string.filelink_error_no_file
    Sdk.SidecarFileLinkErrorNoSpace -> R.string.filelink_error_no_space
    Sdk.SidecarFileLinkErrorNoLink -> R.string.filelink_error_no_link
    Sdk.SidecarFileLinkErrorOtherNetwork -> R.string.filelink_error_other_network
    Sdk.SidecarFileLinkErrorNotAllowed -> R.string.filelink_error_not_allowed
    Sdk.SidecarFileLinkErrorNotServed -> R.string.filelink_error_not_served
    Sdk.SidecarFileLinkErrorEnded -> R.string.filelink_error_ended
    Sdk.SidecarFileLinkErrorSpent -> R.string.filelink_error_spent
    Sdk.SidecarFileLinkErrorChanged -> R.string.filelink_error_changed
    Sdk.SidecarFileLinkErrorCutOff -> R.string.filelink_error_cut_off
    Sdk.SidecarFileLinkErrorExists -> R.string.filelink_error_exists
    else -> R.string.filelink_error_failed
}
