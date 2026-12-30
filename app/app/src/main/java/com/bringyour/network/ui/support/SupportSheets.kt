package com.bringyour.network.ui.support

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitStaleLine
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCardColor
import com.bringyour.network.ui.kit.kitIconColors
import com.bringyour.network.ui.kit.kitPanelColor
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.settings.connections.SignedDisclosureText
import com.bringyour.network.ui.settings.disclosures.DisclosureUi
import com.bringyour.network.ui.settings.disclosures.asked
import com.bringyour.network.ui.settings.disclosures.disclosureWords
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The notice whole (S3): who reads what is sent, what could be exposed and
 * what stays private, in the policy's own words and their language. Until the
 * person has said they understand it, it asks; later it only shows. It closes
 * by itself once they have.
 */
@Composable
internal fun SupportNoticeSheet(ui: SupportUi, text: DisclosureUi, actions: SupportActions, onClose: () -> Unit) {
    val asks = !text.acknowledged
    val asked = remember { asks }
    LaunchedEffect(asks) { if (asked && !asks) onClose() }
    LaunchedEffect(text.textVersion, text.textRevision, text.locale) { actions.openedNotice(text) }
    val reading = if (asks) rememberKitAsked(remember(text) { text.asked }) else null
    KitSheet(
        title = stringResource(if (asks) R.string.support_first_title else R.string.support_urnetwork),
        onDismiss = onClose,
        foot = {
            if (asks) {
                KitButtonPair(
                    secondary = { KitButton(KitAction(stringResource(R.string.not_now), onClick = onClose), KitWeight.Secondary, fill = true) },
                    primary = {
                        KitButton(
                            KitAction(stringResource(R.string.support_understand), enabled = reading?.read == true) { actions.acknowledge(text) },
                            KitWeight.Primary, fill = true, busy = ui.noticeBusy,
                        )
                    },
                )
            } else {
                KitButton(KitAction(stringResource(R.string.close), onClick = onClose), KitWeight.Secondary, fill = true)
            }
        },
        asked = reading,
    ) {
        when (ui.noticeErrorId) {
            Sdk.SidecarSupportNoticeErrorNone -> Unit
            Sdk.SidecarSupportNoticeErrorChanged -> SupportSheetLine(stringResource(R.string.support_notice_changed))
            else -> SupportSheetLine(stringResource(R.string.support_not_saved))
        }
        SupportNoticeText(text)
    }
}

@Composable
internal fun ColumnScope.SupportNoticeText(text: DisclosureUi) {
    val words = disclosureWords(text)
    for (line in listOf(text.summary, text.labelText, text.asksText)) {
        if (line.isNotEmpty()) SignedDisclosureText(line, text.locale, KitType.body, TextPrimary)
    }
    for ((title, lines) in listOf(words.exposed to text.exposed, words.privateTitle to text.privateLines)) {
        if (lines.isEmpty()) continue
        KitSectionTitle(title, Modifier.padding(top = KitSpace.xl))
        KitGroup {
            lines.forEach { line ->
                Box(Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.m)) {
                    SignedDisclosureText(line, text.locale, KitType.body, TextPrimary)
                }
            }
        }
    }
    KitNote(words.edition, Modifier.padding(top = KitSpace.s))
}

@Composable
private fun SupportSheetLine(text: String) {
    Text(text, style = KitType.detail, color = TextDanger, modifier = Modifier.padding(bottom = KitSpace.m))
}

/**
 * What to add to the message (S2): pictures from the system's picker, which
 * gives the app those alone, the support bundle and this phone's logs. Each
 * can be seen first, and nothing goes unless it is switched on.
 */
@Composable
internal fun SupportAttachSheet(ui: SupportUi, picking: SupportPicking, actions: SupportActions) {
    val limit = ui.fileMaxCount
    // the picker's own lower bound is two
    val many = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(limit.coerceAtLeast(2))) { uris ->
        actions.pick(uris.map { it.toString() })
    }
    KitSheet(
        title = stringResource(R.string.support_attach_title),
        onDismiss = actions::closeAttach,
        foot = {
            val count = ui.selection.checkedCount
            KitButton(
                KitAction(
                    if (count == 0) stringResource(R.string.done) else pluralStringResource(R.plurals.support_attach_add, count, count),
                    enabled = !picking.busy && !ui.selectionBusy,
                    onClick = actions::attach,
                ),
                KitWeight.Primary, fill = true,
            )
        },
    ) {
        SupportAttachContent(ui, picking, actions) {
            many.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }
}

@Composable
internal fun ColumnScope.SupportAttachContent(ui: SupportUi, picking: SupportPicking, actions: SupportActions, onChoose: () -> Unit) {
    val files = remember(ui.selection.files) { ui.selection.files.filterNot { it.deviceLogs } }
    val busy = picking.busy || ui.selectionBusy
    val choose = KitAction(stringResource(R.string.choose_photo), onClick = onChoose)
    // the picture shown whole
    var viewed by remember { mutableStateOf<SupportFile?>(null) }
    KitGroup {
        KitRow(
            title = stringResource(R.string.support_attach_screenshot),
            supporting = if (files.isEmpty()) null else pluralStringResource(R.plurals.support_screenshots, files.size, files.size),
            end = when {
                busy -> KitEnd.Busy(stringResource(R.string.loading))
                files.isEmpty() -> KitEnd.Act(choose)
                else -> KitEnd.Switch(ui.selection.filesChecked, actions::checkFiles)
            },
        )
        if (files.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = KitSpace.edge, vertical = KitSpace.s),
                horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                files.forEach { file ->
                    SupportThumbnail(file, picking.settings, onOpen = { viewed = file }, onRemove = { actions.removeFile(file.key) })
                }
                // the logs are one of the message's files too
                if (ui.selection.files.size < ui.fileMaxCount && !busy) KitButton(choose, KitWeight.Text, Modifier.weight(1f, fill = false))
            }
        }
    }
    val refused = picking.failed || ui.selectionErrorId == Sdk.SidecarSupportFileErrorRefused
    when {
        ui.selectionErrorId == Sdk.SidecarSupportFileErrorLimit ->
            KitNote(pluralStringResource(R.plurals.support_image_limit, ui.fileMaxCount, ui.fileMaxCount), Modifier.padding(top = KitSpace.s))
        refused -> KitNote(stringResource(R.string.support_image_refused), Modifier.padding(top = KitSpace.s))
    }
    KitGroup(Modifier.padding(top = KitSpace.l)) {
        KitRow(
            title = stringResource(R.string.support_attach_bundle),
            supporting = stringResource(R.string.support_attach_bundle_line),
            end = KitEnd.Switch(ui.selection.bundleChecked, actions::checkBundle),
        )
        KitRow(title = stringResource(R.string.support_preview), end = KitEnd.Go(), onClick = actions::readBundle)
    }
    ui.deviceLogs?.let { SupportDeviceLogsRow(it, actions) }
    KitNote(stringResource(R.string.support_attach_note), Modifier.padding(top = KitSpace.s))
    viewed?.let { file -> SupportPictureSheet(file, picking.settings) { viewed = null } }
}

/** This phone's logs: the switch shows them first, and it is on once they were added. */
@Composable
private fun SupportDeviceLogsRow(logs: SupportDeviceLogs, actions: SupportActions) {
    val added = logs.stateId == Sdk.SidecarSupportDeviceLogsAdded
    KitGroup(Modifier.padding(top = KitSpace.l)) {
        KitRow(
            title = stringResource(R.string.support_attach_device_logs),
            supporting = if (added) Formatter.formatShortFileSize(LocalContext.current, logs.byteCount) else stringResource(R.string.support_device_logs_hint),
            end = when (logs.stateId) {
                Sdk.SidecarSupportDeviceLogsReading -> KitEnd.Busy(stringResource(R.string.loading))
                else -> KitEnd.Switch(added) { on -> if (on) actions.readDeviceLogs() else actions.removeDeviceLogs() }
            },
        )
        if (added) KitRow(title = stringResource(R.string.support_preview), end = KitEnd.Go(), onClick = actions::readDeviceLogs)
    }
    if (logs.stateId == Sdk.SidecarSupportDeviceLogsFailed) {
        KitStaleLine(stringResource(R.string.support_device_logs_failed), Modifier.padding(top = KitSpace.s), onRetry = actions::readDeviceLogs)
    }
}

/** This phone's logs whole, as they go: nothing is added before the person was shown them and said so here. */
@Composable
internal fun SupportDeviceLogsSheet(logs: SupportDeviceLogs, actions: SupportActions) {
    val reading = rememberKitAsked("${logs.partCount}:${logs.byteCount}")
    KitSheet(
        title = stringResource(R.string.support_device_logs_title),
        onDismiss = actions::closeDeviceLogs,
        foot = { SupportDeviceLogsFoot(logs, reading.read, actions) },
        asked = reading,
    ) { SupportDeviceLogsContent(logs, actions) }
}

@Composable
internal fun ColumnScope.SupportDeviceLogsFoot(logs: SupportDeviceLogs, read: Boolean, actions: SupportActions) {
    if (!logs.canAdd) KitNote(stringResource(R.string.support_device_logs_files_full), Modifier.padding(bottom = KitSpace.s))
    KitButtonPair(
        secondary = { KitButton(KitAction(stringResource(R.string.cancel), onClick = actions::closeDeviceLogs), KitWeight.Secondary, fill = true) },
        primary = {
            KitButton(
                KitAction(stringResource(R.string.support_device_logs_add), enabled = logs.canAdd && read, onClick = actions::addDeviceLogs),
                KitWeight.Primary, fill = true,
            )
        },
    )
}

@Composable
internal fun ColumnScope.SupportDeviceLogsContent(logs: SupportDeviceLogs, actions: SupportActions) {
    Text(stringResource(R.string.support_device_logs_warning), style = KitType.body, color = TextPrimary)
    // its own list: the text is up to 1 MB, and a part is asked for as it comes into view
    LazyColumn(
        Modifier
            .padding(top = KitSpace.m)
            .fillMaxWidth()
            .heightIn(max = 480.dp)
            .clip(KitShape.small)
            .background(kitPanelColor())
            .padding(horizontal = KitSpace.m, vertical = KitSpace.s),
    ) {
        items(logs.partCount) { index ->
            // the next part starts a line of its own
            val text = remember(logs, index) { actions.deviceLogsPart(index).removeSuffix("\n") }
            SelectionContainer { Text(text, style = KitType.code, color = TextPrimary) }
        }
    }
}

/** A picture as it will be sent, small: a tap shows it whole. */
@Composable
private fun SupportThumbnail(file: SupportFile, settings: SupportImageSettings, onOpen: () -> Unit, onRemove: () -> Unit) {
    val image = rememberSupportImage(file.path, settings.thumbnailEdgePixelCount)
    val preview = stringResource(R.string.support_preview)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(72.dp).clip(KitShape.small).background(kitCardColor()).clickable(onClickLabel = preview, role = Role.Image, onClick = onOpen),
        ) {
            if (image != null) Image(image, file.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        IconButton(onClick = onRemove, colors = kitIconColors()) {
            Icon(Icons.Filled.Close, stringResource(R.string.remove), Modifier.size(KitSpace.l), tint = TextMuted)
        }
    }
}

@Composable
private fun rememberSupportImage(path: String, maxEdge: Int): ImageBitmap? {
    val image by produceState<ImageBitmap?>(null, path, maxEdge) {
        value = withContext(Dispatchers.IO) { supportThumbnail(path, maxEdge)?.asImageBitmap() }
    }
    return image
}

@Composable
private fun SupportPictureSheet(file: SupportFile, settings: SupportImageSettings, onClose: () -> Unit) {
    val image = rememberSupportImage(file.path, settings.imageMaxEdgePixelCount)
    KitSheet(title = stringResource(R.string.support_preview), onDismiss = onClose) {
        if (image != null) Image(image, file.name, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
    }
}

/** The support bundle whole: every event it holds, as support would read it. */
@Composable
internal fun SupportBundleSheet(bundle: SupportBundle, actions: SupportActions) {
    KitSheet(
        title = stringResource(R.string.support_attach_bundle),
        onDismiss = actions::closeBundle,
        foot = { KitButton(KitAction(stringResource(R.string.close), onClick = actions::closeBundle), KitWeight.Secondary, fill = true) },
    ) { SupportBundleContent(bundle, actions) }
}

@Composable
internal fun ColumnScope.SupportBundleContent(bundle: SupportBundle, actions: SupportActions) {
    val events = pluralStringResource(R.plurals.support_bundle_events, bundle.eventCount, bundle.eventCount)
    when (bundle.read.shown.body) {
        KitBody.Skeleton -> KitSkeleton(4, lines = 1)
        KitBody.Content -> {
            Text(events, style = KitType.body, color = TextPrimary)
            if (0 < bundle.omittedCount) {
                KitNote(pluralStringResource(R.plurals.support_bundle_omitted, bundle.omittedCount, bundle.omittedCount))
            }
            // its own list: a bundle holds hundreds of lines
            LazyColumn(
                Modifier
                    .padding(top = KitSpace.s)
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .clip(KitShape.small)
                    .background(kitPanelColor())
                    .padding(horizontal = KitSpace.m, vertical = KitSpace.s),
            ) { items(bundle.lines) { line -> Text(line, style = KitType.code, color = TextPrimary) } }
        }
        KitBody.Empty -> KitMessage(events)
        else -> KitMessage(stringResource(R.string.load_failed), action = KitAction(stringResource(R.string.retry), onClick = actions::readBundle))
    }
}

/** What the person's agents may do here (§28.6): their own act in the app, which the notice says they can take. */
@Composable
internal fun SupportAgentsSheet(ui: SupportUi, actions: SupportActions, automatic: SupportAutomatic? = null, onClose: () -> Unit) {
    KitSheet(title = stringResource(R.string.support_agents), onDismiss = onClose) { SupportAgentsContent(ui, actions, automatic) }
}

@Composable
internal fun ColumnScope.SupportAgentsContent(ui: SupportUi, actions: SupportActions, automatic: SupportAutomatic? = null) {
    val agents = ui.agents
    val policy = stringResource(R.string.support_agents_policy)
    if (ui.failedActId == Sdk.SidecarSupportActAgents || automatic?.failed == true) SupportSheetLine(stringResource(R.string.support_not_saved))
    KitGroup {
        KitRow(
            title = stringResource(R.string.support_agents_write),
            supporting = policy.takeIf { agents.networkWriteOff },
            enabled = !agents.networkWriteOff,
            end = KitEnd.Switch(agents.mayWrite, onChange = { actions.setAgents(it, agents.mayAttach) }, busy = agents.busy && !agents.networkWriteOff),
        )
        KitRow(
            title = stringResource(R.string.support_agents_logs),
            supporting = policy.takeIf { agents.networkAttachOff },
            enabled = agents.mayWrite && !agents.networkWriteOff && !agents.networkAttachOff,
            end = KitEnd.Switch(agents.mayAttach, onChange = { actions.setAgents(agents.mayWrite, it) }, busy = agents.busy && agents.mayWrite && !agents.networkWriteOff && !agents.networkAttachOff),
        )
    }
    if (automatic?.shown == true) SupportAutomaticContent(automatic, actions::setAutomatic)
}

/** After a delete, the person's own record of the item: another question, how it goes, and what a team keeps. */
@Composable
internal fun SupportErasureSheet(erasure: SupportErasure, actions: SupportActions) {
    val offered = erasure.stateId == Sdk.SidecarSupportErasureOffered
    val failed = erasure.stateId == Sdk.SidecarSupportErasureFailed
    KitSheet(
        title = stringResource(R.string.support_erase_title),
        onDismiss = actions::closeErasure,
        foot = {
            if (offered || failed) {
                KitButtonPair(
                    secondary = {
                        KitButton(KitAction(stringResource(R.string.not_now), onClick = actions::closeErasure), KitWeight.Secondary, fill = true)
                    },
                    primary = {
                        KitButton(
                            KitAction(
                                stringResource(if (failed) R.string.retry else R.string.support_erase),
                                danger = true, onClick = { actions.eraseRecord(erasure.entry) },
                            ),
                            KitWeight.Primary, fill = true,
                        )
                    },
                )
            } else {
                KitButton(KitAction(stringResource(R.string.close), onClick = actions::closeErasure), KitWeight.Secondary, fill = true)
            }
        },
    ) { SupportErasureContent(erasure) }
}

@Composable
internal fun ColumnScope.SupportErasureContent(erasure: SupportErasure) {
    val line = when (erasure.stateId) {
        Sdk.SidecarSupportErasureOffered -> R.string.support_erase_text
        Sdk.SidecarSupportErasureRuns -> R.string.support_erase_runs
        Sdk.SidecarSupportErasureDone -> R.string.support_erase_done
        else -> R.string.support_erase_failed
    }
    Text(stringResource(line, erasure.entry), style = KitType.body, color = TextPrimary)
    if (erasure.stateId == Sdk.SidecarSupportErasureRuns && 0 < erasure.entryCount) {
        KitNote(stringResource(R.string.support_record_count, erasure.erasedCount, erasure.entryCount), Modifier.padding(top = KitSpace.s))
    }
    if (erasure.waits) KitNote(stringResource(R.string.support_record_waiting), Modifier.padding(top = KitSpace.s))
    if (0 < erasure.unreadCount) KitNote(stringResource(R.string.support_record_unread), Modifier.padding(top = KitSpace.s))
    when {
        // only the answer tells whether the person is in a Team, so it is said before the act too
        erasure.stateId == Sdk.SidecarSupportErasureOffered -> KitNote(stringResource(R.string.support_record_team), Modifier.padding(top = KitSpace.s))
        erasure.teamKeepsRow -> KitNote(stringResource(R.string.support_erase_team), Modifier.padding(top = KitSpace.s))
    }
}

/** The scan found what looks like a secret: it names the file and never the words, and sends only on the person's yes. */
@Composable
internal fun SupportSecretConfirm(fileName: String, actions: SupportActions) {
    KitConfirm(
        title = stringResource(R.string.support_secret_title),
        body = stringResource(R.string.support_secret_text),
        confirm = KitAction(stringResource(R.string.support_send_anyway), danger = true, onClick = actions::sendAnyway),
        onDismiss = actions::keepEditing,
        extra = if (fileName.isEmpty()) null else ({ KitNote(stringResource(R.string.support_secret_file, pageName(fileName))) }),
    )
}
