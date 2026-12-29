package com.bringyour.network.ui.support

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.onEscape
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSpinner
import com.bringyour.network.ui.kit.KitStaleLine
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCardColor
import com.bringyour.network.ui.kit.kitIconColors
import com.bringyour.network.ui.kit.writtenText
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.ButtonBlue
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.labelOnButtonBlue
import com.bringyour.sdk.Sdk

/**
 * Where the person writes to support (S1): support's notice above it, whole
 * and always, then what goes with the message, and the field. Until the
 * notice is acknowledged a touch of the field opens it (S3); without it there
 * is no field, only why.
 */
@Composable
internal fun SupportComposer(
    ui: SupportUi,
    field: TextFieldValue,
    actions: SupportActions,
    onNotice: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().imePadding().navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(KitSpace.s),
    ) {
        if (ui.unreadWay.isNotEmpty()) {
            KitButton(
                KitAction(
                    pluralStringResource(R.plurals.support_unread, ui.unreadCount, ui.unreadCount),
                    icon = if (ui.unreadWay == Sdk.SidecarSupportUnreadUp) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    onClick = actions::unread,
                ),
                KitWeight.Text,
                Modifier.align(Alignment.CenterHorizontally),
            )
        }
        if (ui.bannerId != Sdk.SidecarSupportBannerNone) {
            // a connection that comes back is noticed by itself
            val retry = if (ui.bannerId == Sdk.SidecarSupportBannerUnreached) actions::refresh else null
            KitStaleLine(stringResource(R.string.support_unreached), onRetry = retry)
        }
        SupportFailure(ui)
        when (ui.composerId) {
            // the room it will take, so nothing moves when it comes
            Sdk.SidecarSupportComposerWaiting -> Box(Modifier.fillMaxWidth().height(KitSpace.target))
            Sdk.SidecarSupportComposerNoNotice ->
                KitStaleLine(stringResource(R.string.support_notice_unavailable), onRetry = actions::refresh)
            Sdk.SidecarSupportComposerClosed ->
                KitNote(stringResource(supportClosed(ui.closedReasonId) ?: R.string.support_not_open))
            else -> {
                SupportNoticeLine(ui, onNotice)
                SupportAttached(ui, actions)
                SupportField(ui, field, actions, onNotice)
            }
        }
    }
}

/** The notice's summary, never cut, and the way to all of it. At a new version it says so until the person opens it. */
@Composable
private fun SupportNoticeLine(ui: SupportUi, onNotice: () -> Unit) {
    val notice = ui.notice ?: return
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (notice.changed) Text(stringResource(R.string.support_notice_changed), style = KitType.detail, color = Amber)
            Text(notice.summary, style = KitType.detail.merge(writtenText), color = TextMuted)
        }
        KitButton(KitAction(stringResource(R.string.support_read_more), onClick = onNotice), KitWeight.Text)
    }
}

/** What just went wrong, until the next act. Said as it comes: nothing else on the screen moves. */
@Composable
private fun SupportFailure(ui: SupportUi) {
    val context = LocalContext.current
    val line = supportRefusal(ui.refusalId)?.let { stringResource(it) } ?: when (ui.failedActId) {
        Sdk.SidecarSupportActDelete -> stringResource(R.string.support_delete_failed, ui.failedId)
        Sdk.SidecarSupportActResend -> stringResource(R.string.support_refused)
        Sdk.SidecarSupportActDiscard -> stringResource(R.string.support_discard_failed)
        else -> return
    }
    val more = when {
        ui.retryAtMillis != 0L -> stringResource(R.string.support_retry_at, DateFormat.getTimeFormat(context).format(ui.retryAtMillis))
        else -> ui.refusalDetail
    }
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
        Text(line, style = KitType.detail, color = TextDanger)
        if (more.isNotEmpty()) Text(more, style = KitType.detail, color = TextMuted)
    }
}

/** What goes with the message: the item it goes on with, the pictures, this phone's logs and the support bundle, each with its Remove. */
@Composable
private fun SupportAttached(ui: SupportUi, actions: SupportActions) {
    // the logs have a switch of their own, and are here only while it is on
    val files = ui.attached.files.filter { ui.attached.filesChecked || it.deviceLogs }
    if (ui.replyEntry.isEmpty() && files.isEmpty() && !ui.attached.bundleChecked) return
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
        verticalArrangement = Arrangement.spacedBy(KitSpace.s),
    ) {
        if (ui.replyEntry.isNotEmpty()) SupportTag(stringResource(R.string.support_reply_on, ui.replyEntry), !ui.sending, actions::clearReply)
        files.forEach { file -> SupportTag(file.name, !ui.sending) { actions.removeFile(file.key) } }
        if (ui.attached.bundleChecked) SupportTag(stringResource(R.string.support_attach_bundle), !ui.sending, actions::removeBundle)
    }
}

@Composable
private fun SupportTag(text: String, enabled: Boolean, onRemove: () -> Unit) {
    Row(
        Modifier.clip(KitShape.small).background(kitCardColor()).padding(start = KitSpace.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = KitType.detail, color = TextPrimary, modifier = Modifier.weight(1f, fill = false))
        IconButton(onClick = onRemove, enabled = enabled, colors = kitIconColors(), modifier = Modifier.focusRing(CircleShape)) {
            Icon(Icons.Filled.Close, stringResource(R.string.remove), Modifier.size(KitSpace.l), tint = TextMuted)
        }
    }
}

/** Attach, the field and Send. */
@Composable
private fun SupportField(ui: SupportUi, field: TextFieldValue, actions: SupportActions, onNotice: () -> Unit) {
    SupportInput(
        field = field, sending = ui.sending, canSend = ui.canSend, onType = actions::type, onSend = actions::send,
        replyEntry = ui.replyEntry, onAttach = actions::openAttach,
        onNotice = if (ui.composerId == Sdk.SidecarSupportComposerAsksFirst) onNotice else null,
    )
}

/** The field and Send, with Attach where there is one. Until [onNotice] is done, a touch of the field runs it. */
@Composable
internal fun SupportInput(
    field: TextFieldValue,
    sending: Boolean,
    canSend: Boolean,
    onType: (TextFieldValue) -> Unit,
    onSend: () -> Unit,
    // the item the message goes on with: a new one takes the keyboard
    replyEntry: String = "",
    onAttach: (() -> Unit)? = null,
    onNotice: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpace.s), verticalAlignment = Alignment.Bottom) {
        if (onAttach != null) {
            IconButton(
                onClick = onAttach,
                enabled = !sending,
                colors = kitIconColors(),
                modifier = Modifier.focusRing(CircleShape),
            ) {
                Icon(Icons.Filled.AttachFile, stringResource(R.string.support_attach_title))
            }
        }
        Box(Modifier.weight(1f)) {
            if (onNotice != null) SupportFieldButton(field.text, onNotice) else SupportText(replyEntry, sending, field, onType)
        }
        if (sending) {
            Box(Modifier.size(KitSpace.target), contentAlignment = Alignment.Center) {
                KitSpinner(stringResource(R.string.support_status_sending))
            }
        } else {
            IconButton(
                onClick = onSend,
                enabled = canSend,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = ButtonBlue, contentColor = labelOnButtonBlue(KitType.body),
                    disabledContainerColor = kitCardColor(), disabledContentColor = TextFaint,
                ),
                modifier = Modifier.focusRing(CircleShape),
            ) {
                Icon(Icons.Filled.ArrowUpward, stringResource(R.string.send))
            }
        }
    }
}

/** The field while the notice waits to be read: a touch opens it. */
@Composable
private fun SupportFieldButton(draft: String, onNotice: () -> Unit) {
    Box(
        Modifier
            .fieldShape(kitCardColor())
            .clickable(role = Role.Button, onClick = onNotice)
            .padding(horizontal = KitSpace.edge, vertical = KitSpace.m),
    ) {
        Text(draft.ifEmpty { stringResource(R.string.support_write) }, style = KitType.body, color = TextMuted, maxLines = 6)
    }
}

@Composable
private fun SupportText(replyEntry: String, sending: Boolean, field: TextFieldValue, onType: (TextFieldValue) -> Unit) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    // the keyboard comes when the person said to reply, and never because the screen was made again
    var focusedFor by remember { mutableStateOf(replyEntry) }
    LaunchedEffect(replyEntry) {
        if (replyEntry != focusedFor && replyEntry.isNotEmpty()) runCatching { focus.requestFocus() }
        focusedFor = replyEntry
    }
    val label = stringResource(R.string.support_write)
    BasicTextField(
        value = field,
        onValueChange = onType,
        enabled = !sending,
        textStyle = KitType.body.copy(color = if (sending) TextMuted else TextPrimary).merge(writtenText),
        cursorBrush = SolidColor(BlueMedium),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        maxLines = 6,
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focus)
            .onEscape {
                focusManager.clearFocus()
                true
            },
        decorationBox = { inner ->
            Box(Modifier.fieldShape(kitCardColor()).padding(horizontal = KitSpace.edge, vertical = KitSpace.m)) {
                if (field.text.isEmpty()) Text(label, style = KitType.body, color = TextMuted)
                inner()
            }
        },
    )
}

private fun Modifier.fieldShape(fill: Color): Modifier = this
    .fillMaxWidth()
    .defaultMinSize(minHeight = KitSpace.target)
    .clip(KitShape.small)
    .background(fill)
