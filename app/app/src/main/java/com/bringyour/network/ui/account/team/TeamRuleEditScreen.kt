package com.bringyour.network.ui.account.team

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isSensitiveData
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.bot.programs.DateDialog
import com.bringyour.network.ui.bot.programs.workDuration
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageDate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What the page of an open rule asks for. Nothing of it is saved: the rule goes into the draft with [keep]. */
internal interface TeamRuleEditActions {
    fun name(text: String) = Unit
    fun note(text: String) = Unit
    fun add(fieldId: String, text: String) = Unit
    fun remove(fieldId: String, text: String) = Unit
    fun way(id: String, on: Boolean) = Unit

    // 0 for never
    fun expires(millis: Long) = Unit
    fun approverCount(count: Long) = Unit
    fun maxDuration(millis: Long) = Unit

    // what can be chosen for a field, with what is searched in it
    fun choices(fieldId: String, query: String) = Unit
    fun keep() = Unit
    fun leave() = Unit
}

// the two sheets that are no field's of the policy
private const val SHEET_EXPIRES = "expires"
private const val SHEET_AT_MOST = "at_most"

private const val MINUTE_MILLIS = 60_000L
private const val HOUR_MILLIS = 60 * MINUTE_MILLIS
private const val DAY_MILLIS = 24 * HOUR_MILLIS

/** The times that a request rule offers; another one that the policy has is shown beside them. */
private val AT_MOST = listOf(HOUR_MILLIS, 8 * HOUR_MILLIS, DAY_MILLIS, 7 * DAY_MILLIS, 30 * DAY_MILLIS, NO_END_MILLIS)

/** The kinds of a new rule, asked for before its page opens. */
@Composable
internal fun TeamNewRuleSheet(onDismiss: () -> Unit, onNew: (request: Boolean) -> Unit) {
    KitSheet(title = stringResource(R.string.team_rules_new), onDismiss = onDismiss) { TeamNewRuleContent(onNew) }
}

@Composable
internal fun TeamNewRuleContent(onNew: (request: Boolean) -> Unit) {
    KitGroup {
        KitRow(stringResource(R.string.team_rules_new_access), titleLines = KIT_WHOLE, end = KitEnd.Go(), onClick = { onNew(false) })
        KitRow(
            title = stringResource(R.string.team_rules_new_request),
            supporting = stringResource(R.string.team_role_rule_request),
            titleLines = KIT_WHOLE,
            end = KitEnd.Go(),
            onClick = { onNew(true) },
        )
    }
}

/**
 * One rule being written (TM7), over [heading], its own name: whom it is for,
 * what it opens and with what, each chosen and never typed as the policy's text.
 */
@Composable
internal fun TeamRuleEditFrame(editor: TeamRuleEditorUi, heading: String, actions: TeamRuleEditActions) {
    // the field or time whose sheet is open
    var open by rememberSaveable(editor.id) { mutableStateOf("") }
    var leaving by rememberSaveable(editor.id) { mutableStateOf(false) }
    val leave = { if (editor.losesWork) leaving = true else actions.leave() }
    BackHandler(onBack = leave)
    val fields = teamRuleFields(editor)
    val kept = if (editor.keptKeys.isEmpty()) null else stringResource(R.string.team_rule_kept, teamSelectors(editor.keptKeys))
    val meanwhile = stringResource(R.string.team_rule_meanwhile)
    val request = stringResource(R.string.team_role_rule_request)
    val needed = stringResource(R.string.team_rules_approvals_needed)
    val comment = stringResource(R.string.team_rule_comment)
    KitScreen(
        title = heading,
        onBack = leave,
        foot = {
            TeamFootNote(editor.problem?.let { teamProblem(it) })
            KitButton(
                KitAction(stringResource(if (editor.isNew) R.string.add else R.string.done), enabled = editor.canKeep, onClick = actions::keep),
                KitWeight.Primary,
                fill = true,
            )
        },
    ) {
        KitColumn {
            if (editor.changedMeanwhile) block("meanwhile") { KitMessage(meanwhile) }
            if (editor.request) note(request, key = "request")
            group("fields") {
                fields.forEach { field ->
                    KitRow(
                        title = field.label,
                        modifier = Modifier.semantics { isSensitiveData = true },
                        supporting = field.value,
                        end = KitEnd.Go(field.empty),
                        onClick = { open = field.id },
                    )
                }
            }
            if (editor.request) {
                title(needed, key = "title:needed")
                block("needed") {
                    KitChoice(
                        options = listOf(1L, 2L).map { KitOption(it, kitCount(it)) },
                        selected = editor.approverCount,
                        onSelect = actions::approverCount,
                    )
                }
            }
            group("times") {
                if (editor.request) {
                    KitRow(stringResource(R.string.team_rules_at_most), end = KitEnd.Go(teamAtMost(editor.maxDurationMillis)), onClick = { open = SHEET_AT_MOST })
                }
                KitRow(stringResource(R.string.expires), end = KitEnd.Go(teamExpires(editor.expiresMillis)), onClick = { open = SHEET_EXPIRES })
            }
            block("name") { TeamDraftText(editor.id, editor.name, stringResource(R.string.approval_field_record_name), lines = 1, onText = actions::name) }
            block("note") { TeamDraftText(editor.id, editor.note, stringResource(R.string.team_rule_note), lines = NOTE_LINES, onText = actions::note) }
            if (editor.comment.isNotEmpty()) {
                title(comment, key = "title:comment")
                block("comment") { KitCode(editor.comment) }
            }
            kept?.let { note(it, key = "kept") }
        }
    }
    when (open) {
        "" -> Unit
        SHEET_EXPIRES -> TeamExpiresSheet(editor.expiresMillis, actions::expires) { open = "" }
        SHEET_AT_MOST -> TeamAtMostSheet(editor.maxDurationMillis, actions::maxDuration) { open = "" }
        else -> TeamRuleFieldSheet(editor, open, fields.firstOrNull { it.id == open }?.label.orEmpty(), actions) { open = "" }
    }
    if (leaving) {
        KitConfirm(
            title = stringResource(R.string.team_rules_discard_title),
            body = stringResource(R.string.team_rules_discard_body),
            confirm = KitAction(stringResource(R.string.programs_discard), danger = true) {
                leaving = false
                actions.leave()
            },
            onDismiss = { leaving = false },
        )
    }
}

private const val NOTE_LINES = 4

/** A field of the open rule as its row shows it. [empty] stands at the row's end where nothing was chosen. */
private class TeamRuleField(val id: String, val label: String, val value: String?, val empty: String?)

@Composable
private fun teamRuleFields(editor: TeamRuleEditorUi): List<TeamRuleField> {
    val choose = stringResource(R.string.cloud_choose)

    @Composable
    fun field(id: String, label: String, value: String?, empty: String?) = TeamRuleField(id, label, value, if (value == null) empty else null)
    return listOfNotNull(
        field(FIELD_FROM, stringResource(R.string.approval_field_from), teamPartNames(editor.from), choose),
        field(FIELD_TO, stringResource(R.string.approval_field_reaches), teamPartNames(editor.to), choose),
        field(FIELD_ALLOW, stringResource(R.string.approval_field_allows), teamWayNames(editor.ways.filter { it.on }.map { it.id }), choose),
        field(FIELD_PORTS, stringResource(R.string.approval_field_ports), teamPartNames(editor.ports), stringResource(R.string.team_rule_every_port)),
        if (editor.request) null else field(FIELD_VIA, stringResource(R.string.team_rules_via), teamPartNames(editor.via), null),
        if (editor.request) field(FIELD_APPROVERS, stringResource(R.string.team_rules_approvers), teamPartNames(editor.approvers), choose) else null,
    )
}

@Composable
internal fun teamWayNames(ids: List<String>): String? {
    val names = ids.map { teamWayName(it) }
    return if (names.isEmpty()) null else names.joinToString(", ")
}

@Composable
private fun teamAtMost(millis: Long): String =
    if (NO_END_MILLIS <= millis) stringResource(R.string.approval_word_no_end) else workDuration(millis / 1000, LocalConfiguration.current.locales[0])

@Composable
private fun teamExpires(millis: Long): String = if (millis == 0L) stringResource(R.string.never) else pageDate(millis, time = true)

/** A name or a note that is being written, of the rule or the role with [key]. What stands in it is the person's while that is open. */
@Composable
internal fun TeamDraftText(key: Any, text: String, label: String, lines: Int, enabled: Boolean = true, onText: (String) -> Unit) {
    var typed by rememberSaveable(key, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(text)) }
    URTextInput(
        value = typed,
        onValueChange = {
            val changed = it.text != typed.text
            typed = it
            if (changed) onText(it.text)
        },
        label = label,
        maxLines = lines,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    )
}

// --------------------------------------------------------------- one field

/** What stands in a field, and what else can: taken out and put in at the tap. */
@Composable
private fun TeamRuleFieldSheet(editor: TeamRuleEditorUi, field: String, label: String, actions: TeamRuleEditActions, onDone: () -> Unit) {
    LaunchedEffect(editor.id, field) { if (field != FIELD_ALLOW) actions.choices(field, "") }
    KitSheet(
        title = label,
        onDismiss = onDone,
        foot = { KitButton(KitAction(stringResource(R.string.done), onClick = onDone), KitWeight.Primary, fill = true) },
    ) {
        if (field == FIELD_ALLOW) TeamRuleWays(editor.ways, actions) else TeamRuleParts(editor, field, actions)
    }
}

/** What a rule can allow, each with the policy's own word under it. */
@Composable
internal fun TeamRuleWays(ways: List<TeamRuleWay>, actions: TeamRuleEditActions) {
    KitGroup {
        ways.forEach { way ->
            KitRow(
                title = teamWayName(way.id),
                supporting = if (teamWay(way.id) == null) null else pageAddress(way.id),
                titleLines = KIT_WHOLE,
                end = KitEnd.Switch(way.on) { actions.way(way.id, it) },
            )
        }
    }
}

@Composable
internal fun TeamRuleParts(editor: TeamRuleEditorUi, field: String, actions: TeamRuleEditActions) {
    var text by remember(field) { mutableStateOf(TextFieldValue()) }
    val held = editor.parts(field)
    val choices = if (editor.choiceFieldId == field) editor.choices else emptyList()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        if (held.isNotEmpty()) {
            KitGroup {
                held.forEach { part ->
                    TeamPartRow(part, KitEnd.Act(KitAction(stringResource(R.string.remove), onClick = { actions.remove(field, part.text) })))
                }
            }
        } else if (field == FIELD_PORTS) {
            KitNote(stringResource(R.string.team_rule_every_port))
        }
        KitSearch(
            value = text,
            onChange = {
                text = it
                actions.choices(field, it.text)
            },
            label = stringResource(if (field == FIELD_PORTS) R.string.team_rule_port_label else R.string.team_rule_search),
        )
        if (choices.isNotEmpty()) {
            KitGroup {
                choices.forEach { part ->
                    TeamPartRow(part, KitEnd.Act(KitAction(stringResource(R.string.add), onClick = {
                        actions.add(field, part.text)
                        text = TextFieldValue()
                    })))
                }
            }
        } else if (text.text.isNotBlank()) {
            KitMessage(stringResource(R.string.bot_agents_no_match))
        }
        if (editor.choiceFieldId == field && editor.moreChoices) KitNote(stringResource(R.string.team_rules_more))
    }
}

/** An entry of a rule with its one act; the whole row does it. */
@Composable
internal fun TeamPartRow(part: TeamRulePart, end: KitEnd) {
    KitRow(
        title = teamPartName(part),
        modifier = Modifier.semantics { isSensitiveData = true },
        titleLines = KIT_WHOLE,
        supporting = teamPartFacts(part),
        end = end,
    )
}

// -------------------------------------------------------------------- times

@Composable
private fun TeamExpiresSheet(millis: Long, onExpires: (Long) -> Unit, onDone: () -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    if (picking) {
        DateDialog(
            date = if (millis == 0L) null else Instant.ofEpochMilli(millis).atZone(zone).toLocalDate(),
            onDone = onDone,
            onDate = { onExpires(teamDayEnd(it, zone)) },
        )
        return
    }
    KitSheet(title = stringResource(R.string.expires), onDismiss = onDone) {
        KitGroup {
            KitRow(
                title = stringResource(R.string.never),
                end = KitEnd.Choice(millis == 0L),
                onClick = {
                    onExpires(0)
                    onDone()
                },
            )
            KitRow(
                title = stringResource(R.string.team_rule_date),
                supporting = if (millis == 0L) null else pageDate(millis, time = true),
                end = KitEnd.Go(),
                onClick = { picking = true },
            )
        }
    }
}

/** The last minute of a day: a rule that expires on it is in force all that day. */
internal fun teamDayEnd(day: LocalDate, zone: ZoneId): Long = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - MINUTE_MILLIS

@Composable
private fun TeamAtMostSheet(millis: Long, onAtMost: (Long) -> Unit, onDone: () -> Unit) {
    KitSheet(title = stringResource(R.string.team_rules_at_most), onDismiss = onDone) {
        KitGroup {
            teamAtMostChoices(millis).forEach { choice ->
                KitRow(
                    title = teamAtMost(choice),
                    end = KitEnd.Choice(choice == millis),
                    onClick = {
                        onAtMost(choice)
                        onDone()
                    },
                )
            }
        }
    }
}

/** The offered times, with the rule's own among them. */
internal fun teamAtMostChoices(millis: Long): List<Long> = if (millis <= 0L) AT_MOST else (AT_MOST + millis).distinct().sorted()
