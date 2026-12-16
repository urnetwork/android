package com.bringyour.network.ui.settings.approvals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bringyour.network.R

@Composable
internal fun eventTitle(event: ApprovalEvent): String =
    stringResource(R.string.settings_calendar_event, event.index.toString(), event.operation, event.fields.title)

@Composable
internal fun CalendarCards(batch: ApprovalCalendar, selected: Set<Long>, canSelect: Boolean, toggle: (Long) -> Unit) {
    Field(R.string.name_label, batch.name)
    Field(R.string.settings_calendar_link, batch.label)
    Field(R.string.bot_agent_host, batch.host)
    Field(R.string.account, batch.account)
    Field(R.string.settings_calendar_audience, batch.audience)
    if (batch.changed.isNotBlank()) Text(batch.changed, color = MaterialTheme.colorScheme.error)
    batch.flags.forEach { Text(it) }
    if (canSelect) Text(stringResource(R.string.settings_calendar_selection_preview))
    batch.events.forEach { event ->
        HorizontalDivider()
        Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (canSelect) Choice(eventTitle(event), event.index in selected, true) { toggle(event.index) }
            else Text(eventTitle(event), style = MaterialTheme.typography.titleMedium)
            Field(R.string.settings_calendar_event_id, event.uid)
            Field(R.string.settings_calendar_occurrence, event.occurrence)
            Field(R.string.settings_calendar_revision, event.expected)
            event.before?.let {
                Text(stringResource(R.string.settings_calendar_before), style = MaterialTheme.typography.titleSmall)
                EventFields(it)
                Text(stringResource(R.string.settings_calendar_requested), style = MaterialTheme.typography.titleSmall)
            }
            EventFields(event.fields, event.before)
            Field(R.string.settings_calendar_mails, event.mails.joinToString("\n").ifEmpty { stringResource(R.string.none) })
            Field(R.string.settings_calendar_claimed_source, event.source)
            Field(R.string.settings_calendar_sender, event.sender)
            Field(R.string.burner_subject, event.subject)
            Field(R.string.settings_calendar_snippet, event.snippet)
            event.flags.forEach { Text(it) }
        }
    }
}

@Composable
private fun EventFields(fields: ApprovalEventFields, previous: ApprovalEventFields? = null) {
    val none = stringResource(R.string.none)
    fun change(value: String, old: String?) = if (value.isEmpty() && !old.isNullOrEmpty()) none else value
    Field(R.string.settings_calendar_title, change(fields.title, previous?.title))
    Field(R.string.settings_calendar_start, change(fields.start, previous?.start))
    Field(R.string.settings_calendar_end, change(fields.end, previous?.end))
    Field(R.string.settings_calendar_zone, change(fields.zone, previous?.zone))
    Field(R.string.settings_calendar_all_day, stringResource(if (fields.allDay) R.string.yes else R.string.no))
    Field(R.string.settings_calendar_recurrence, change(fields.recurrence, previous?.recurrence))
    Field(R.string.settings_calendar_location, change(fields.location, previous?.location))
    Field(R.string.reengage_reminders_channel_name, change(fields.reminders.joinToString("\n"), previous?.reminders?.joinToString("\n")))
    Field(R.string.settings_calendar_attendees, change(fields.attendees.joinToString("\n"), previous?.attendees?.joinToString("\n")))
    Field(R.string.settings_calendar_description, change(fields.description, previous?.description))
}
