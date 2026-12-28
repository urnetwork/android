package com.bringyour.network.ui.burner.compose

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.theme.CursorColor
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/**
 * The fields of a message: who it is from, whom it goes to, its subject and
 * its text. None takes a word while the message is sent or waits for an
 * approval of its very words.
 */
@Composable
internal fun ComposeFields(ui: ComposeUi, texts: ComposeTexts, picks: ComposePicks, actions: ComposeActions) {
    var copiesAsked by rememberSaveable { mutableStateOf(false) }
    val copies = copiesAsked || ui.cc.entered.isNotEmpty() || ui.bcc.entered.isNotEmpty() ||
        texts.cc.value.text.isNotEmpty() || texts.bcc.value.text.isNotEmpty()
    val toFocus = remember { FocusRequester() }
    val textFocus = remember { FocusRequester() }
    // the keyboard comes once for each time the form is filled in, and never
    // because the screen was made again
    var focusTaken by rememberSaveable { mutableLongStateOf(0) }
    LaunchedEffect(ui.startNumber) {
        if (focusTaken != ui.startNumber) {
            focusTaken = ui.startNumber
            if (!ui.locked) runCatching { if (ui.kind == Sdk.SidecarMailComposeReply) textFocus.requestFocus() else toFocus.requestFocus() }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
        KitGroup {
            FromRow(ui, actions)
            Recipients(Sdk.SidecarMailRecipientsTo, R.string.burner_to_label, ui.to, texts.to, ui.locked, actions, toFocus)
            if (copies) {
                Recipients(Sdk.SidecarMailRecipientsCc, R.string.burner_cc, ui.cc, texts.cc, ui.locked, actions)
                Recipients(Sdk.SidecarMailRecipientsBcc, R.string.burner_bcc, ui.bcc, texts.bcc, ui.locked, actions)
            }
            SubjectRow(texts.subject, ui.locked, actions)
        }
        if (!ui.locked) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                if (!copies) KitButton(KitAction(stringResource(R.string.burner_add_copies)) { copiesAsked = true }, KitWeight.Text)
                AttachButton(ui, picks, actions)
            }
        }
        AttachedFiles(ui, actions)
        TextArea(texts.text, ui.locked, textFocus, actions)
    }
}

/** The address it goes out from. With more than one, a tap chooses. */
@Composable
private fun FromRow(ui: ComposeUi, actions: ComposeActions) {
    var choosing by remember { mutableStateOf(false) }
    val chooses = !ui.locked && !ui.fromCategory && (1 < ui.froms.size || ui.from.isEmpty() && ui.froms.isNotEmpty())
    val address = if (ui.from.isEmpty()) stringResource(R.string.burner_choose_from) else pageAddress(ui.from)
    KitRow(
        title = stringResource(R.string.burner_from),
        supporting = if (ui.fromCategory) stringResource(R.string.burner_reply_as_category, address) else null,
        end = if (chooses) KitEnd.Go(address) else KitEnd.Value(address),
        onClick = if (chooses) ({ choosing = true }) else null,
    )
    if (choosing) {
        KitSheet(title = stringResource(R.string.burner_from), onDismiss = { choosing = false }) {
            KitGroup {
                for (from in ui.froms) {
                    KitRow(
                        title = pageAddress(from),
                        end = KitEnd.Choice(from == ui.from),
                        onClick = {
                            choosing = false
                            actions.setFrom(from)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FieldRow(@StringRes labelId: Int, content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = KitSpace.edge, vertical = KitSpace.xs),
        horizontalArrangement = Arrangement.spacedBy(KitSpace.m),
    ) {
        // beside the first line of what is in the field, however many it has
        Box(Modifier.heightIn(min = KitSpace.target).widthIn(min = labelWidth), contentAlignment = Alignment.CenterStart) {
            Text(stringResource(labelId), style = KitType.detail, color = TextMuted)
        }
        Box(Modifier.weight(1f).heightIn(min = KitSpace.target), contentAlignment = Alignment.CenterStart) { content() }
    }
}

private val labelWidth = 56.dp

/** To, Cc or Bcc: each address a chip that a tap removes, and the one being typed after them. */
@Composable
private fun Recipients(
    field: String,
    @StringRes labelId: Int,
    recipients: ComposeRecipients,
    typed: ComposeText,
    locked: Boolean,
    actions: ComposeActions,
    focus: FocusRequester = remember { FocusRequester() },
) {
    val label = stringResource(labelId)
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    FieldRow(labelId) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            for (recipient in recipients.entered) {
                RecipientChip(recipient, locked) { actions.removeRecipient(field, recipient.address) }
            }
            if (!locked) {
                BasicTextField(
                    value = typed.value,
                    onValueChange = { next -> typed.type(next) { text, number -> actions.setRecipientText(field, text, number) } },
                    singleLine = true,
                    textStyle = KitType.body.copy(
                        color = TextPrimary,
                        // an address reads left to right in every language
                        textDirection = TextDirection.Ltr,
                        // what is typed stands right after the addresses before it
                        textAlign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left,
                    ),
                    cursorBrush = SolidColor(CursorColor),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = {
                            actions.enterRecipients(field)
                            focusManager.moveFocus(FocusDirection.Down)
                        },
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minWidth = 120.dp, minHeight = KitSpace.target)
                        .focusRequester(focus)
                        .onFocusChanged {
                            // what was typed is an address once the person moves on
                            if (focused && !it.isFocused) actions.enterRecipients(field)
                            focused = it.isFocused
                        }
                        .semantics { contentDescription = label },
                    decorationBox = { inner ->
                        Box(Modifier.heightIn(min = KitSpace.target), contentAlignment = Alignment.CenterStart) { inner() }
                    },
                )
            }
        }
    }
}

@Composable
private fun RecipientChip(recipient: ComposeRecipient, locked: Boolean, onRemove: () -> Unit) {
    val remove = stringResource(R.string.remove)
    InputChip(
        selected = false,
        enabled = !locked,
        onClick = onRemove,
        label = {
            Text(
                pageAddress(recipient.address),
                style = KitType.detail,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
                modifier = Modifier.widthIn(max = 220.dp),
            )
        },
        trailingIcon = if (locked) {
            null
        } else {
            { Icon(Icons.Filled.Close, contentDescription = remove, modifier = Modifier.size(InputChipDefaults.IconSize)) }
        },
        colors = InputChipDefaults.inputChipColors(
            labelColor = if (recipient.bad) Red else TextPrimary,
            trailingIconColor = if (recipient.bad) Red else TextMuted,
            disabledLabelColor = TextMuted,
        ),
    )
}

@Composable
private fun SubjectRow(subject: ComposeText, locked: Boolean, actions: ComposeActions) {
    val label = stringResource(R.string.burner_subject)
    val focusManager = LocalFocusManager.current
    FieldRow(R.string.burner_subject) {
        BasicTextField(
            value = subject.value,
            onValueChange = { next -> subject.type(next, actions::setSubject) },
            enabled = !locked,
            singleLine = true,
            textStyle = KitType.body.copy(color = if (locked) TextMuted else TextPrimary, textDirection = TextDirection.Content),
            cursorBrush = SolidColor(CursorColor),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth().heightIn(min = KitSpace.target), contentAlignment = Alignment.CenterStart) { inner() }
            },
        )
    }
}

@Composable
private fun TextArea(text: ComposeText, locked: Boolean, focus: FocusRequester, actions: ComposeActions) {
    val hint = stringResource(R.string.burner_write)
    BasicTextField(
        value = text.value,
        onValueChange = { next -> text.type(next, actions::setText) },
        enabled = !locked,
        textStyle = KitType.body.copy(color = if (locked) TextMuted else TextPrimary, textDirection = TextDirection.Content),
        cursorBrush = SolidColor(CursorColor),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = hint },
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().heightIn(min = 200.dp)) {
                if (text.value.text.isEmpty()) Text(hint, style = KitType.body, color = TextFaint)
                inner()
            }
        },
    )
}
