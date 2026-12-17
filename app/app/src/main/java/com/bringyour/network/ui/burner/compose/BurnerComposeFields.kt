package com.bringyour.network.ui.burner.compose

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.burner.contentDirection
import com.bringyour.network.ui.theme.CursorColor
import com.bringyour.network.ui.theme.FloatingEdgeBorder
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.Pink
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground

// an address reads left to right in every language
private val addressDirection = TextStyle(textDirection = TextDirection.Ltr)

/**
 * The fields of a message: who it is from, whom it goes to, its subject and
 * its text. Each is one line until it needs more; none takes a word while the
 * message is sent or waits for an approval.
 */
@Composable
internal fun BurnerComposeFields(
    view: BurnerComposeView,
    kind: BurnerComposeKind,
    starts: Int,
    actions: BurnerComposeActions,
) {
    val form = view.form
    var copiesAsked by rememberSaveable { mutableStateOf(false) }
    val copies = copiesAsked || form.cc != BurnerRecipients() || form.bcc != BurnerRecipients()
    val toFocus = remember { FocusRequester() }
    val textFocus = remember { FocusRequester() }
    // the keyboard comes once for each time the form is filled in, and never
    // because the screen was made again
    var focusTaken by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(starts) {
        if (focusTaken != starts) {
            focusTaken = starts
            if (!view.locked && view.result == null) {
                runCatching { if (kind == BurnerComposeKind.REPLY) textFocus.requestFocus() else toFocus.requestFocus() }
            }
        }
    }

    BurnerFromRow(from = form.from, froms = view.froms, enabled = !view.locked, choose = actions::chooseFrom)
    BurnerRecipientRow(
        field = BurnerRecipientField.TO,
        labelId = R.string.burner_to_label,
        view = view,
        actions = actions,
        focus = toFocus,
        end = {
            if (!copies && !view.locked) {
                TextButton(onClick = { copiesAsked = true }) {
                    Text(stringResource(id = R.string.burner_add_copies))
                }
            }
        },
    )
    if (copies) {
        BurnerRecipientRow(BurnerRecipientField.CC, R.string.burner_cc, view, actions)
        BurnerRecipientRow(BurnerRecipientField.BCC, R.string.burner_bcc, view, actions)
    }
    BurnerSubjectRow(subject = form.subject, enabled = !view.locked, edit = actions::editSubject)
    BurnerTextArea(
        text = form.text,
        starts = starts,
        enabled = !view.locked,
        focus = textFocus,
        edit = actions::editText,
    )
}

/** One field: its name, and what is in it. */
@Composable
private fun BurnerFieldRow(
    @StringRes labelId: Int,
    modifier: Modifier = Modifier,
    end: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    Column {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // beside the first line of what is in the field, however many it has
            Box(
                modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 64.dp, max = 112.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(stringResource(id = labelId), style = MaterialTheme.typography.bodyMedium, color = TextMuted)
            }
            Box(modifier = Modifier.weight(1f).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) { content() }
            Box(modifier = Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) { end() }
        }
        HorizontalDivider(color = MainBorderBase)
    }
}

/** The address it goes out from. With more than one, a tap chooses. */
@Composable
private fun BurnerFromRow(from: String, froms: List<String>, enabled: Boolean, choose: (String) -> Unit) {
    var shown by remember { mutableStateOf(false) }
    val chooses = enabled && 1 < froms.size || enabled && from.isEmpty() && froms.isNotEmpty()
    BurnerFieldRow(
        labelId = R.string.burner_from,
        modifier = if (chooses) Modifier.clickable(role = Role.DropdownList) { shown = true } else Modifier,
        end = {
            if (chooses) {
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = TextMuted)
            }
        },
    ) {
        if (from.isEmpty()) {
            Text(
                stringResource(id = R.string.burner_choose_from),
                style = MaterialTheme.typography.bodyLarge,
                color = Pink,
            )
        } else {
            Text(
                from,
                style = MaterialTheme.typography.bodyLarge.merge(addressDirection),
                color = if (enabled) TextOnBackground else TextMuted,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        }
        DropdownMenu(
            expanded = shown,
            onDismissRequest = { shown = false },
            containerColor = MainTintedBackgroundBase,
            // the light theme's floating hairline
            border = FloatingEdgeBorder,
        ) {
            for (address in froms) {
                DropdownMenuItem(
                    text = { Text(address, style = MaterialTheme.typography.bodyMedium.merge(addressDirection)) },
                    onClick = {
                        shown = false
                        choose(address)
                    },
                )
            }
        }
    }
}

/** To, Cc or Bcc: each address a chip that a tap removes, and the one being typed after them. */
@Composable
private fun BurnerRecipientRow(
    field: BurnerRecipientField,
    @StringRes labelId: Int,
    view: BurnerComposeView,
    actions: BurnerComposeActions,
    focus: FocusRequester = remember { FocusRequester() },
    end: @Composable () -> Unit = {},
) {
    val recipients = view.form.field(field)
    val label = stringResource(id = labelId)
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    BurnerFieldRow(labelId = labelId, end = end) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            for (address in recipients.entered) {
                val bad = address in view.badAddresses
                InputChip(
                    selected = false,
                    enabled = !view.locked,
                    onClick = { actions.removeRecipient(field, address) },
                    label = {
                        Text(
                            address,
                            style = MaterialTheme.typography.bodyMedium.merge(addressDirection),
                            maxLines = 1,
                            overflow = TextOverflow.MiddleEllipsis,
                            modifier = Modifier.widthIn(max = 220.dp),
                        )
                    },
                    trailingIcon = if (view.locked) {
                        null
                    } else {
                        {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(id = R.string.remove),
                                modifier = Modifier.size(InputChipDefaults.IconSize),
                            )
                        }
                    },
                    colors = InputChipDefaults.inputChipColors(
                        labelColor = if (bad) Red else TextOnBackground,
                        trailingIconColor = if (bad) Red else TextMuted,
                        disabledLabelColor = TextMuted,
                    ),
                )
            }
            if (!view.locked) {
                BasicTextField(
                    value = recipients.typed,
                    onValueChange = { actions.typeRecipients(field, it) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.merge(addressDirection).copy(
                        color = TextOnBackground,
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
                        .defaultMinSize(minWidth = 120.dp, minHeight = 48.dp)
                        .focusRequester(focus)
                        .onFocusChanged {
                            // what was typed is an address once the person moves on
                            if (focused && !it.isFocused) {
                                actions.enterRecipients(field)
                            }
                            focused = it.isFocused
                        }
                        .semantics { contentDescription = label },
                    decorationBox = { typed ->
                        Box(modifier = Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) { typed() }
                    },
                )
            }
        }
    }
}

@Composable
private fun BurnerSubjectRow(subject: String, enabled: Boolean, edit: (String) -> Unit) {
    val label = stringResource(id = R.string.burner_subject)
    val focusManager = LocalFocusManager.current
    BurnerFieldRow(labelId = R.string.burner_subject) {
        BasicTextField(
            value = subject,
            onValueChange = edit,
            enabled = enabled,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.merge(contentDirection)
                .copy(color = if (enabled) TextOnBackground else TextMuted),
            cursorBrush = SolidColor(CursorColor),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = label },
            decorationBox = { written ->
                Box(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    contentAlignment = Alignment.CenterStart,
                ) { written() }
            },
        )
    }
}

/** The text. An answer is written above what it answers, so the cursor begins at the top. */
@Composable
private fun BurnerTextArea(
    text: String,
    starts: Int,
    enabled: Boolean,
    focus: FocusRequester,
    edit: (String) -> Boolean,
) {
    val hint = stringResource(id = R.string.burner_write)
    var held by remember(starts) { mutableStateOf(TextFieldValue(text, selection = TextRange.Zero)) }
    // what the model holds is what shows: it did not take everything
    val value = if (held.text == text) held else TextFieldValue(text, selection = TextRange(text.length))
    Spacer(modifier = Modifier.size(8.dp))
    BasicTextField(
        value = value,
        onValueChange = { next ->
            if (next.text == text || edit(next.text)) {
                held = next
            }
        },
        enabled = enabled,
        textStyle = MaterialTheme.typography.bodyLarge.merge(contentDirection)
            .copy(color = if (enabled) TextOnBackground else TextMuted),
        cursorBrush = SolidColor(CursorColor),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focus)
            .semantics { contentDescription = hint },
        decorationBox = { written ->
            Box(modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp)) {
                if (text.isEmpty()) {
                    Text(hint, style = MaterialTheme.typography.bodyLarge, color = TextFaint)
                }
                written()
            }
        },
    )
}
