package com.bringyour.network.ui.bot.files.document

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.delay

// how long the typing rests before a field is written into the file
private const val REST_MILLIS = 400L
private const val LONG_LINES = 6

/** The fields of a PDF file as an ordinary form, and what was put on its pages and isn't saved. */
@Composable
internal fun PdfForm(pdf: PdfUi, state: PdfState, actions: DocumentActions, canEdit: Boolean, modifier: Modifier = Modifier) {
    val entries = remember(pdf.fields) { pdfEntries(pdf.fields) }
    val list = rememberLazyListState()
    var asked by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(state.goal, entries) {
        val goal = state.goal ?: return@LaunchedEffect
        val name = pdf.fields.getOrNull(goal)?.name
        val at = entries.indexOfFirst { it.index == goal }.takeIf { 0 <= it } ?: entries.indexOfFirst { it.field.name == name }
        if (at < 0) return@LaunchedEffect
        list.scrollToItem(at)
        asked = entries[at].index
        state.goal = null
    }
    LazyColumn(modifier, list, contentPadding = PaddingValues(horizontal = KitSpace.edge, vertical = KitSpace.s)) {
        items(entries, key = { it.key }, contentType = { it.field.kindId }) { entry ->
            Column(Modifier.fillMaxWidth().padding(bottom = KitSpace.s)) {
                PdfEntryView(entry, state, actions, canEdit, goes = asked == entry.index) { asked = null }
            }
        }
        if (pdf.added.isNotEmpty()) {
            item("added") { KitSectionTitle(stringResource(R.string.file_doc_added)) }
            items(pdf.added, key = { "added:${it.id}" }) { added ->
                KitGroup(Modifier.padding(bottom = KitSpace.s)) {
                    KitRow(
                        title = if (added.isNote) untrusted(added.text) else stringResource(R.string.file_doc_sign),
                        end = KitEnd.Act(KitAction(stringResource(R.string.remove), danger = true) { actions.removeAdded(added.id) }),
                    )
                }
            }
        }
    }
}

/** What a form calls a field. One that has to be filled in has a star, as on paper. */
private fun PdfField.title(): String = untrusted(label.ifEmpty { name }) + if (isRequired) " *" else ""

@Composable
private fun PdfEntryView(entry: PdfEntry, state: PdfState, actions: DocumentActions, canEdit: Boolean, goes: Boolean, onGone: () -> Unit) {
    val field = entry.field
    when (field.kindId) {
        Sdk.FilePdfFieldCheck -> KitGroup {
            KitRow(
                title = field.title(),
                end = KitEnd.Switch(field.isOn) { on -> actions.fillField(field.name, if (on) field.onValue else "") },
                enabled = canEdit && field.canEdit,
            )
        }
        Sdk.FilePdfFieldRadio -> {
            KitSectionTitle(field.title())
            KitGroup {
                entry.fields.forEach { button ->
                    KitRow(
                        title = untrusted(button.onValue),
                        end = KitEnd.Choice(button.isOn),
                        enabled = canEdit && button.canEdit,
                        onClick = { actions.fillField(button.name, button.onValue) },
                    )
                }
            }
        }
        Sdk.FilePdfFieldChoice -> PdfChoice(field, state, actions, canEdit && field.canEdit, goes, onGone)
        else -> PdfText(field, state, canEdit && field.canEdit, goes, onGone)
    }
}

internal val PdfField.isOn: Boolean get() = onValue.isNotEmpty() && value == onValue

@Composable
private fun PdfText(field: PdfField, state: PdfState, enabled: Boolean, goes: Boolean, onGone: () -> Unit) {
    val typing = remember(state, field.name) { state.text(field) }
    val requester = remember { FocusRequester() }
    LaunchedEffect(field.value) { typing.hear(field.value) }
    LaunchedEffect(typing.field.text) {
        delay(REST_MILLIS)
        typing.flush()
    }
    LaunchedEffect(goes) {
        if (!goes) return@LaunchedEffect
        if (enabled) requester.requestFocus()
        onGone()
    }
    val title = field.title()
    URTextInput(
        value = typing.field,
        onValueChange = { typing.type(it, field.maxLength) },
        label = title,
        isPassword = field.isSecret,
        enabled = enabled,
        // a form has many fields: each says its own name
        modifier = Modifier.semantics { contentDescription = title }.focusRequester(requester).onFocusChanged { if (!it.isFocused) typing.flush() },
        maxLines = if (field.isLong) LONG_LINES else 1,
    )
}

/** One of the form's choices, or words of the person's own where the form allows them. */
@Composable
private fun PdfChoice(field: PdfField, state: PdfState, actions: DocumentActions, enabled: Boolean, goes: Boolean, onGone: () -> Unit) {
    val choices = field.options.map { option ->
        KitAction(untrusted(option), checked = option == field.value) {
            if (field.canTypeAny) state.text(field).choose(option) else actions.fillField(field.name, option)
        }
    }
    if (field.canTypeAny) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { PdfText(field, state, enabled, goes, onGone) }
            ToolMenu(field.title(), choices, icon = Icons.Filled.ArrowDropDown, enabled = enabled)
        }
        return
    }
    LaunchedEffect(goes) { if (goes) onGone() }
    KitNote(field.title())
    ToolMenu(field.title(), choices, words = untrusted(field.value), enabled = enabled)
}
