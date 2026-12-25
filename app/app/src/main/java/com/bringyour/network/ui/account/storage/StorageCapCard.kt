package com.bringyour.network.ui.account.storage

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.theme.TextMuted

/** What the cap editor offers: the phone's own default is a cache's alone (ST4). */
private enum class StorageCapChoice(@StringRes val label: Int) {
    DEFAULT(R.string.storage_cache_default),
    NONE(R.string.storage_cap_none),
    LIMIT(R.string.storage_cap_limit),
}

/**
 * ST4's cap: closed, a button; open, the choices with a size typed in GB, Save
 * and Cancel. It changes this device's store where it holds one, or else its
 * cache, and never the network store another device holds.
 */
@Composable
internal fun ColumnScope.StorageCapEditor(
    part: StorageDevicePart,
    step: StorageStep?,
    setCap: (Long) -> Unit,
    setCacheCap: (Long) -> Unit,
) {
    val cache = part is StorageDevicePart.Cache
    val cap = when (part) {
        is StorageDevicePart.Holder -> part.capByteCount
        is StorageDevicePart.Cache -> part.cacheCapByteCount
    }
    var editing by rememberSaveable(cache) { mutableStateOf(false) }
    val sending = (step as? StorageStep.Sending)?.act == (if (cache) StorageAct.CACHE_CAP else StorageAct.CAP)
    if (!editing) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = { editing = true },
                enabled = step == null,
                modifier = Modifier.focusRing(shape = CircleShape),
            ) {
                Text(stringResource(if (cache) R.string.storage_cache_change else R.string.storage_cap_change))
            }
            if (sending) CircularProgressIndicator(modifier = Modifier.size(24.dp))
        }
        return
    }
    // kept as they were opened: a new reading of the store never moves what the person is choosing
    var choice by rememberSaveable(cache) { mutableStateOf(if (cap == 0L) StorageCapChoice.NONE else StorageCapChoice.LIMIT) }
    var size by rememberSaveable(cache) { mutableStateOf(storageCapText(cap)) }
    Column(Modifier.fillMaxWidth().selectableGroup()) {
        for (offered in StorageCapChoice.entries) {
            if (offered == StorageCapChoice.DEFAULT && !cache) continue
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .selectable(selected = choice == offered, role = Role.RadioButton, onClick = { choice = offered }),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RadioButton(selected = choice == offered, onClick = null)
                Column {
                    Text(stringResource(offered.label), style = MaterialTheme.typography.bodyMedium)
                    if (offered == StorageCapChoice.NONE) {
                        Text(
                            stringResource(R.string.storage_cap_none_line),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                }
            }
        }
    }
    if (choice == StorageCapChoice.LIMIT) {
        OutlinedTextField(
            value = size,
            onValueChange = { size = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            isError = size.isNotEmpty() && storageCapBytes(size) == null,
            label = { Text(stringResource(R.string.storage_cap_size)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        )
    }
    Text(
        stringResource(if (cache) R.string.storage_cache_line else R.string.storage_cap_line),
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted,
    )
    val byteCount = when (choice) {
        StorageCapChoice.DEFAULT -> STORAGE_CACHE_CAP_DEFAULT
        StorageCapChoice.NONE -> 0L
        StorageCapChoice.LIMIT -> storageCapBytes(size)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                if (byteCount != null) {
                    editing = false
                    if (cache) setCacheCap(byteCount) else setCap(byteCount)
                }
            },
            enabled = step == null && byteCount != null,
            modifier = Modifier.focusRing(shape = CircleShape),
        ) {
            Text(stringResource(R.string.save))
        }
        TextButton(onClick = { editing = false }, modifier = Modifier.focusRing(shape = CircleShape)) {
            Text(stringResource(R.string.cancel))
        }
    }
}

/**
 * ST4's storage format of the store this device holds: off until the person
 * turns it on, then two deletions of their own, off too. What a change does is
 * asked first, and of a deletion that it is for good; one that only keeps more
 * goes at once.
 */
@Composable
internal fun StorageFormatCard(
    format: StorageFormat,
    step: StorageStep?,
    setFormat: (StorageFormat, StorageFormat) -> Unit,
) {
    // the format asked about, dropped once the one the person read no longer stands
    var asked by remember(format) { mutableStateOf<StorageFormat?>(null) }
    fun change(next: StorageFormat) {
        if (storageFormatQuestion(format, next) == null) {
            setFormat(format, next)
        } else {
            asked = next
        }
    }
    val sending = (step as? StorageStep.Sending)?.act == StorageAct.FORMAT
    StorageCard {
        StorageFormatSwitch(R.string.storage_format_switch, format.on, step == null, sending) { on ->
            // off takes both deletions with it
            change(StorageFormat(on = on))
        }
        Text(stringResource(R.string.storage_format_line), style = MaterialTheme.typography.bodySmall, color = TextMuted)
        if (format.on) {
            StorageFormatSwitch(R.string.storage_format_purge, format.purge, step == null, false) { change(format.copy(purge = it)) }
            StorageFormatSwitch(R.string.storage_format_drop, format.drop, step == null, false) { change(format.copy(drop = it)) }
        }
    }
    val next = asked
    val question = next?.let { storageFormatQuestion(format, it) }
    if (next != null && question != null) {
        StorageFormatDialog(
            question = question,
            confirm = {
                asked = null
                setFormat(format, next)
            },
            cancel = { asked = null },
        )
    }
}

@Composable
private fun StorageFormatSwitch(
    @StringRes label: Int,
    on: Boolean,
    enabled: Boolean,
    sending: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(value = on, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(label), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (sending) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp))
        } else {
            Switch(checked = on, onCheckedChange = null, enabled = enabled)
        }
    }
}

private val StorageFormatQuestion.title: Int
    @StringRes get() = when (this) {
        StorageFormatQuestion.ON -> R.string.storage_format_on
        StorageFormatQuestion.OFF -> R.string.storage_format_off
        StorageFormatQuestion.PURGE -> R.string.storage_format_purge
        StorageFormatQuestion.DROP -> R.string.storage_format_drop
    }

private val StorageFormatQuestion.line: Int
    @StringRes get() = when (this) {
        StorageFormatQuestion.ON -> R.string.storage_format_on_line
        StorageFormatQuestion.OFF -> R.string.storage_format_off_line
        StorageFormatQuestion.PURGE -> R.string.storage_format_purge_line
        StorageFormatQuestion.DROP -> R.string.storage_format_drop_line
    }

@Composable
private fun StorageFormatDialog(question: StorageFormatQuestion, confirm: () -> Unit, cancel: () -> Unit) {
    val deletes = question == StorageFormatQuestion.PURGE || question == StorageFormatQuestion.DROP
    FoldSafeBasicAlertDialog(onDismissRequest = cancel) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(question.title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(question.line))
            Button(
                onClick = confirm,
                modifier = Modifier.fillMaxWidth(),
                colors = if (deletes) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) {
                Text(stringResource(question.title))
            }
            TextButton(onClick = cancel, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.cancel))
            }
        }
    }
}
