package com.bringyour.network.ui.support

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.onEscape
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.OnHueFill
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground

/**
 * Where the person writes to support (S1): the notice's line above it, always,
 * and what goes with the message. Until the whole notice is acknowledged the
 * field is a button that opens it (S3); without the notice, or after a send
 * the sdk answered with an error, there is no field, only why.
 */
@Composable
internal fun SupportComposerBar(
    ui: SupportUi,
    draft: String,
    composerFocus: Int,
    actions: SupportActions,
) {
    val composer = ui.composer
    // the keyboard comes once for each time the model asks, and never because
    // the screen was made again. Kept here rather than in the field, which is
    // made only as the composer opens, after the model asked
    var focusTaken by rememberSaveable { mutableIntStateOf(composerFocus) }
    if (composer is SupportComposer.Hidden) {
        return
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(PageBackground)
            .imePadding()
            .navigationBarsPadding()
            .tabletReadableColumn()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        ui.notice?.let { SupportNoticeLine(it) }
        when (composer) {
            SupportComposer.Hidden -> Unit
            SupportComposer.Waiting -> SupportComposerSpace()
            is SupportComposer.NoNotice -> SupportClosedLine(
                line = stringResource(id = R.string.support_notice_unavailable),
                message = composer.message,
                retry = actions::retry,
            )
            is SupportComposer.Closed -> SupportClosedLine(
                line = stringResource(id = R.string.support_refused),
                message = composer.message,
                retry = actions::retry,
            )
            is SupportComposer.AsksFirst -> {
                SupportDisclosureLine(disclosure = composer.disclosure, readMore = actions::readNotice)
                SupportField(
                    attach = actions::openAttach,
                    canAttach = true,
                    send = null,
                    sending = false,
                ) {
                    Box(
                        modifier = Modifier
                            .supportFieldShape()
                            .clickable(
                                role = Role.Button,
                                onClick = actions::openFirstNotice,
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        if (draft.isEmpty()) {
                            SupportPlaceholder()
                        } else {
                            // a draft from before the notice asked again
                            Text(
                                draft,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted,
                                maxLines = 6,
                            )
                        }
                    }
                }
            }
            is SupportComposer.Open -> {
                SupportDisclosureLine(disclosure = composer.disclosure, readMore = actions::readNotice)
                SupportAttachedChips(ui = ui, actions = actions)
                SupportField(
                    attach = actions::openAttach,
                    canAttach = !ui.sending,
                    send = actions::send.takeIf { composer.ready && !ui.sending && draft.isNotBlank() },
                    sending = ui.sending,
                ) {
                    SupportTextField(
                        draft = draft,
                        setDraft = actions::editDraft,
                        enabled = !ui.sending,
                        takesFocus = composerFocus != focusTaken,
                        onFocusTaken = { focusTaken = composerFocus },
                    )
                }
            }
        }
    }
}

/**
 * The notice's one line, which stays above the composer, and the way to its
 * whole text. At a new version it says so until the person opens the text.
 */
@Composable
private fun SupportDisclosureLine(disclosure: SupportDisclosure, readMore: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.Info,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(16.dp),
        )
        Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
            if (disclosure.changed) {
                Text(
                    stringResource(id = R.string.support_notice_changed),
                    style = MaterialTheme.typography.labelSmall,
                    color = Amber,
                )
            }
            Text(
                disclosure.summary,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
        TextButton(onClick = readMore) {
            Text(stringResource(id = R.string.support_read_more))
        }
    }
}

/** What just happened to the message, until the next act. */
@Composable
internal fun SupportNoticeLine(notice: SupportNotice) {
    val line = when (notice) {
        is SupportNotice.Refused -> stringResource(id = notice.lineId)
        SupportNotice.Unreadable -> stringResource(id = R.string.support_unreadable)
        is SupportNotice.DeleteFailed -> stringResource(id = R.string.support_delete_failed, notice.entry)
        SupportNotice.ImageRefused -> stringResource(id = R.string.support_image_refused)
        is SupportNotice.ImageLimit -> pluralStringResource(
            id = R.plurals.support_image_limit,
            count = notice.count,
            notice.count,
        )
    }
    val message = when (notice) {
        is SupportNotice.Refused -> notice.detail
        is SupportNotice.DeleteFailed -> notice.message
        else -> ""
    }
    Column(
        // said as it comes: nothing else on the screen moves
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(line, style = MaterialTheme.typography.bodySmall, color = TextDanger)
        if (message.isNotEmpty()) {
            Text(message, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
    }
}

/** Nothing can be written: why, the sdk's own words, and Try again. */
@Composable
private fun SupportClosedLine(line: String, message: String, retry: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(line, style = MaterialTheme.typography.bodySmall, color = TextOnBackground)
            if (message.isNotEmpty()) {
                Text(message, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
        }
        TextButton(onClick = retry) {
            Text(stringResource(id = R.string.try_again))
        }
    }
}

/** The composer's room while the notice is read, so nothing moves when it comes. */
@Composable
private fun SupportComposerSpace() {
    Spacer(modifier = Modifier.fillMaxWidth().height(48.dp))
}

/** What goes with the message: the item it continues, the screenshots, the bundle, each with its remove. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SupportAttachedChips(ui: SupportUi, actions: SupportActions) {
    val images = ui.attachments.sentImages.size
    if (ui.replyTo.isEmpty() && images == 0 && !ui.attachments.bundleChecked) {
        return
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (ui.replyTo.isNotEmpty()) {
            SupportAttachedChip(
                text = stringResource(id = R.string.support_reply_on, ui.replyTo),
                remove = actions::clearReply,
            )
        }
        if (0 < images) {
            SupportAttachedChip(
                text = pluralStringResource(id = R.plurals.support_screenshots, count = images, images),
                remove = actions::removeImages,
            )
        }
        if (ui.attachments.bundleChecked) {
            SupportAttachedChip(
                text = stringResource(id = R.string.support_attach_bundle),
                remove = actions::removeBundle,
            )
        }
    }
}

@Composable
private fun SupportAttachedChip(text: String, remove: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(MainTintedBackgroundBase)
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = TextOnBackground)
        IconButton(onClick = remove) {
            Icon(
                Icons.Filled.Close,
                contentDescription = stringResource(id = R.string.remove),
                tint = TextMuted,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/** The paperclip, the field and Send. */
@Composable
private fun SupportField(
    attach: () -> Unit,
    canAttach: Boolean,
    // null while there is nothing to send, or nothing can be
    send: (() -> Unit)?,
    sending: Boolean,
    field: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        IconButton(
            onClick = attach,
            enabled = canAttach,
            colors = IconButtonDefaults.iconButtonColors(containerColor = MainTintedBackgroundBase, contentColor = TextOnBackground),
        ) {
            Icon(Icons.Filled.AttachFile, contentDescription = stringResource(id = R.string.support_attach_title))
        }
        Box(modifier = Modifier.weight(1f)) {
            field()
        }
        if (sending) {
            Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), color = Pink, strokeWidth = 2.dp)
            }
        } else {
            IconButton(
                onClick = { send?.invoke() },
                enabled = send != null,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = Pink,
                    contentColor = OnHueFill,
                    disabledContainerColor = MainTintedBackgroundBase,
                    disabledContentColor = TextFaint,
                ),
                modifier = Modifier.clip(CircleShape),
            ) {
                Icon(Icons.Filled.ArrowUpward, contentDescription = stringResource(id = R.string.send))
            }
        }
    }
}

@Composable
private fun SupportTextField(
    draft: String,
    setDraft: (String) -> Unit,
    enabled: Boolean,
    takesFocus: Boolean,
    onFocusTaken: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(takesFocus) {
        if (takesFocus) {
            runCatching { focusRequester.requestFocus() }
            onFocusTaken()
        }
    }
    BasicTextField(
        value = draft,
        onValueChange = setDraft,
        enabled = enabled,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = if (enabled) TextOnBackground else TextMuted),
        cursorBrush = SolidColor(BlueMedium),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        maxLines = 6,
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .onEscape {
                focusManager.clearFocus()
                true
            },
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .supportFieldShape()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (draft.isEmpty()) {
                    SupportPlaceholder()
                }
                innerTextField()
            }
        },
    )
}

@Composable
private fun SupportPlaceholder() {
    Text(
        stringResource(id = R.string.support_write),
        style = MaterialTheme.typography.bodyMedium,
        color = TextMuted,
    )
}

private fun Modifier.supportFieldShape(): Modifier = this
    .fillMaxWidth()
    .defaultMinSize(minHeight = 48.dp)
    .clip(RoundedCornerShape(24.dp))
    .background(MainTintedBackgroundBase)
