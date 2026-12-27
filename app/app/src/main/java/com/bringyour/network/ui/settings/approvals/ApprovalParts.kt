package com.bringyour.network.ui.settings.approvals

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitCodeText
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSplitRow
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.kitAskedEnd
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.text
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarApprovalFieldList
import com.bringyour.sdk.SidecarApprovalNote
import com.bringyour.sdk.SidecarApprovalNoteList
import com.bringyour.sdk.SidecarApprovalNoteValueList

// What a request says beside its name, for Pending approvals and for the Bot's cards. The sdk names each sentence, line
// and choice by an id, and the words are the app's; one without words here shows the core's own English. Nothing of a
// request is ever left out, and an id is never shown as if it were a word.

/** A value of a line or of a sentence. */
@Immutable
internal data class ApprovalValue(
    // its name in the words, or for content a SidecarApprovalField*
    val id: String,
    // an Sdk.SidecarApprovalValue*, which says how it is written
    val kindId: String,
    val text: String = "",
    val number: Long = 0,
)

/** One sentence about a request. */
@Immutable
internal data class ApprovalNote(
    // the whole sentence in English
    val text: String,
    // an Sdk.SidecarApprovalNote*, "" for one that is its text alone
    val id: String = "",
    // the line it is about
    val fieldId: String = "",
    val values: List<ApprovalValue> = emptyList(),
)

/** One line of what a request holds. */
@Immutable
internal data class ApprovalField(
    // an Sdk.SidecarApprovalField*
    val labelId: String,
    // the whole line in English
    val text: String,
    // what a change replaces, and whether it does
    val before: String = "",
    val changes: Boolean = false,
    // what the line is called in English
    val name: String = "",
    // empty for a line that is its text alone
    val values: List<ApprovalValue> = emptyList(),
    // an agent or somebody else wrote it
    val outside: Boolean = false,
    // which of several it belongs to, from 1; 0 for the only one
    val entry: Long = 0,
) {
    val taints: Boolean get() = labelId == Sdk.SidecarApprovalFieldTainted && text == "true"
}

/** A request's page, as the core made it. */
@Immutable
internal data class ApprovalPage(
    // the rest says all that the request's text does, in words that this build has
    val worded: Boolean = false,
    // what approving does
    val meanings: List<ApprovalNote> = emptyList(),
    val fields: List<ApprovalField> = emptyList(),
    val warnings: List<ApprovalNote> = emptyList(),
    // why this device takes no approval of it
    val reasons: List<ApprovalNote> = emptyList(),
    // what helps where this device takes none, null for nothing but another device
    val instead: ApprovalNote? = null,
    // what only support asks for
    val support: List<ApprovalField> = emptyList(),
) {
    /** The run read text from outside before it asked: a warning, and no line among the others. */
    val tainted: Boolean get() = fields.any { it.taints }

    /** One of its own sentences says that content from outside was read. */
    val saysOutside: Boolean get() = warnings.any { it.id == Sdk.SidecarApprovalNoteRequestReadOutside }
}

internal fun SidecarApprovalFieldList.fields(): List<ApprovalField> = sdkValues(len(), this::get) {
    ApprovalField(it.labelId, it.text, it.before, it.changes, it.name, it.values?.values().orEmpty(), it.outside, it.entryNumber)
}

internal fun SidecarApprovalNoteList.notes(): List<ApprovalNote> =
    sdkValues(len(), this::get) { it.note() }

internal fun SidecarApprovalNote.note() = ApprovalNote(text, id, fieldId, values?.values().orEmpty())

private fun SidecarApprovalNoteValueList.values(): List<ApprovalValue> =
    sdkValues(len(), this::get) { ApprovalValue(it.id, it.kindId, it.text, it.number) }

/**
 * All that a request says, for a card: what approving does, its lines, its whole [text] where the lines don't say it all,
 * what this device warns of, why it takes no approval, and last what only support asks for. That is no part of what is
 * decided, so Approve doesn't wait for it, as on the request's own page.
 */
@Composable
internal fun ApprovalPageParts(page: ApprovalPage, text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        Column(if (page.support.isEmpty()) Modifier else Modifier.kitAskedEnd(), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            ApprovalNotes(page.meanings)
            ApprovalFields(page.fields)
            if (!page.worded && text.isNotEmpty()) KitCode(text)
            ApprovalNotes(page.warnings, KitTone.Caution)
            ApprovalNotes(page.reasons, KitTone.Caution)
            ApprovalNotes(listOfNotNull(page.instead))
        }
        if (page.support.isNotEmpty()) {
            KitText(
                stringResource(R.string.approval_for_support),
                style = KitType.detail,
                color = TextMuted,
                modifier = Modifier.semantics { heading() },
            )
            ApprovalFields(page.support)
        }
    }
}

/** Sentences, each with what of the request it is about under it: never in it, where that could pass for the app's words. */
@Composable
internal fun ApprovalNotes(notes: List<ApprovalNote>, tone: KitTone? = null) {
    notes.forEach { note ->
        val words = approvalSentence(note)
        if (words == null && note.text.isBlank()) return@forEach
        // the core's own sentence has its values in it
        val about = if (words == null) emptyList() else note.values.filter { it.kindId == Sdk.SidecarApprovalValueContent }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
            KitText(words ?: note.text, style = KitType.detail, color = tone?.text ?: TextPrimary)
            ApprovalFields(about.map { ApprovalField(it.id, it.text) })
        }
    }
}

private val SENTENCE_ASKS = Regex("""%\d[$]s""")

/** A sentence in the person's language; null for one that this build has no words for, or without what they ask for. */
@Composable
internal fun approvalSentence(note: ApprovalNote): String? {
    approvalCountedNoteWords[note.id]?.let { id ->
        val count = note.values.firstOrNull { it.id == "count" } ?: return null
        val days = note.values.firstOrNull { it.id == "days" } ?: return null
        return pluralStringResource(id, count.number.toInt(), count.number.toInt(), days.number.toInt())
    }
    val id = approvalNoteWords[note.id] ?: return null
    val words = stringResource(id)
    if ('%' !in words) return words
    // the name of the line that it is about, or a device with the time when it began what may already have been done, or its last day
    val asked = approvalFieldLabel(note.fieldId)?.let { listOf(stringResource(it)) }
        ?: listOf("device", "time", "day").mapNotNull { said -> note.values.firstOrNull { it.id == said }?.let { approvalValueText(it) } }
    return if (asked.size == SENTENCE_ASKS.findAll(words).distinctBy { it.value }.count()) stringResource(id, *asked.toTypedArray()) else null
}

/** Lines, each its label and its values. */
@Composable
internal fun ApprovalFields(fields: List<ApprovalField>, modifier: Modifier = Modifier) {
    if (fields.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        fields.forEach { ApprovalFieldLine(it) }
    }
}

// the line of the request that lets an outside assistant in
private const val ASSISTANT_CODE = "assistant_code"
private val codeToCompare = KitType.command.copy(fontSize = KitType.title.fontSize, lineHeight = KitType.heading.lineHeight)

/** A value as it stands in its line. */
private class ShownValue(val text: String, val code: Boolean = false)

@Composable
private fun ApprovalFieldLine(field: ApprovalField) {
    val values = shownValues(field)
    val color = if (field.labelId == Sdk.SidecarApprovalFieldTainted && field.text == "true") KitTone.Caution.text else TextPrimary
    val label = @Composable { KitText(approvalFieldName(field), style = KitType.detail, color = TextMuted) }
    if (field.labelId == ASSISTANT_CODE) {
        // the person compares it with what the assistant shows: large, and never cut
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
            label()
            values.forEach { SelectionContainer { KitCodeText(it.text, style = codeToCompare, color = color) } }
        }
    } else if (field.outside || values.any { '\n' in it.text }) {
        // what someone wrote stands whole under its label, as it was written
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
            label()
            values.forEach { value ->
                SelectionContainer { KitCodeText(value.text, style = if (value.code) KitType.command else KitType.detail, color = color) }
            }
        }
    } else {
        KitSplitRow(
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            start = { label() },
            end = {
                Column {
                    values.forEach { KitText(it.text, style = if (it.code) KitType.command else KitType.detail, color = color) }
                }
            },
        )
    }
}

/** The label of a line: this build's words for its id, else what the core calls it. */
@Composable
internal fun approvalFieldName(field: ApprovalField): String {
    val label = approvalFieldLabel(field.labelId)?.let { stringResource(it) }
        ?: field.name.ifEmpty { stringResource(R.string.approval_field_details) }
    val counted = if (0 < field.entry) "$label (${kitCount(field.entry)})" else label
    return kitFacts(counted, if (field.outside) stringResource(R.string.bot_run_untrusted_text) else null).orEmpty()
}

/** All the values of a line, or the core's whole line where this build can't write one of them; then what a change replaces. */
@Composable
private fun shownValues(field: ApprovalField): List<ShownValue> {
    val written = field.values.map { value ->
        ShownValue(
            approvalValueText(value).orEmpty(),
            code = value.kindId == Sdk.SidecarApprovalValueCode || value.kindId == Sdk.SidecarApprovalValueMember,
        )
    }
    val now = if (written.isEmpty() || written.any { it.text.isEmpty() }) listOf(ShownValue(approvalFieldText(field.labelId, field.text))) else written
    if (!field.changes) return now
    return now + ShownValue(stringResource(R.string.settings_calendar_before) + ": " + approvalFieldText(field.labelId, field.before))
}

/** A value as its kind is written; null for one that this build can't write. */
@Composable
internal fun approvalValueText(value: ApprovalValue): String? = when (value.kindId) {
    Sdk.SidecarApprovalValueCount -> kitCount(value.number)
    Sdk.SidecarApprovalValueTime -> approvalTime(value.number)
    Sdk.SidecarApprovalValueDay -> approvalDay(value.number)
    Sdk.SidecarApprovalValueAmount ->
        if (value.text == "USD") kitMoney(value.number, KitMoney.Exact, LocalConfiguration.current.locales[0]) else null
    Sdk.SidecarApprovalValueWord -> approvalValueWords[value.id]?.let { stringResource(it) } ?: value.text.ifEmpty { null }
    Sdk.SidecarApprovalValueContent -> value.text.ifEmpty { stringResource(R.string.none) }
    else -> value.text.ifEmpty { null }
}

/** The very time that is approved, not how far away it is. */
@Composable
internal fun approvalTime(atMillis: Long): String = DateUtils.formatDateTime(
    LocalContext.current,
    atMillis,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
)

/** The day alone, for what is known no closer. */
@Composable
private fun approvalDay(atMillis: Long): String = DateUtils.formatDateTime(
    LocalContext.current,
    atMillis,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH,
)

/** The label of a line, null for one this build doesn't know. */
@StringRes
internal fun approvalFieldLabel(labelId: String): Int? = approvalSharedLabels[labelId] ?: approvalFieldLabels[labelId]
