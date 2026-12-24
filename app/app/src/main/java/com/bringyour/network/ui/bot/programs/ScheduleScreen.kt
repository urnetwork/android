package com.bringyour.network.ui.bot.programs

import android.icu.text.ListFormatter
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFilters
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.writtenIn
import com.bringyour.sdk.Sdk
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** What the schedule page asks its controller for. */
internal interface ScheduleActions {
    fun refresh() = Unit
    fun every(id: String) = Unit
    fun time(hour: Int, minute: Int) = Unit
    fun day(day: String, on: Boolean) = Unit
    fun date(date: String) = Unit
    fun hours(hours: Int) = Unit
    fun hasDue(on: Boolean) = Unit
    fun dueTime(hour: Int, minute: Int) = Unit
    fun dueMinutes(minutes: Int) = Unit
    fun zone(zone: String) = Unit
    fun runner(key: String) = Unit
    fun catchUp(minutes: Long) = Unit
    fun pause(minutes: Long) = Unit
    fun addReach(kindId: String, name: String) = Unit
    fun removeReach(kindId: String, name: String) = Unit
    fun allowsFinish(on: Boolean) = Unit
    fun addFinish(finish: ScheduleFinish) = Unit
    fun removeFinish(key: String) = Unit
    fun runBudget(usd: String) = Unit
    fun monthBudget(usd: String) = Unit
    fun cheapest(reviewVersion: Long, on: Boolean) = Unit
    fun review() = Unit
    fun accept(reviewVersion: Long, key: String, accepted: Boolean) = Unit
    fun act(reviewVersion: Long) = Unit

    // back to the form, which stands
    fun edit() = Unit
}

/** What is open over the form. */
private sealed interface ScheduleOpen {
    data object Time : ScheduleOpen
    data object DueTime : ScheduleOpen
    data object Date : ScheduleOpen
    data object Hours : ScheduleOpen
    data object DueMinutes : ScheduleOpen
    data object CatchUp : ScheduleOpen
    data object Pause : ScheduleOpen
    data class Reach(val kindId: String) : ScheduleOpen
    data object Finish : ScheduleOpen
}

/** T18 in its frame, drawn from state alone: the form, then all of what it allows, on one page. */
@Composable
internal fun ScheduleFrame(ui: ScheduleUi?, host: SidecarHostState, actions: ScheduleActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val failed = stringResource(R.string.programs_failed)
    val words = pageWords(read = read, host = host, empty = failed, failed = failed)
    val schedule = stringResource(R.string.programs_schedule)
    val formed = ui == null || ui.review.stageId == Sdk.SidecarReviewStageForm
    val text = scheduleText()
    var open by rememberScheduleOpen()
    KitScreen(
        title = schedule,
        onBack = if (formed) onBack else actions::edit,
        foot = if (ui?.form == null) null else ({ ReviewFoot(ui.review, schedule, actions::review, actions::act) }),
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {
                val form = ui?.form ?: return@read
                val terms = ui.terms
                if (terms == null) {
                    form(form, text, actions) { open = it }
                } else {
                    reviewPending(ui.review)
                    terms(terms, ui.review, text, actions)
                }
            }
        }
    }
    val form = ui?.form
    if (form != null) ScheduleSheets(open, form, ui.badEntryId, actions) { open = null }
}

@Composable
private fun rememberScheduleOpen() = remember { mutableStateOf<ScheduleOpen?>(null) }

/** The titles of the page's cards, read before its column is laid out. */
private class ScheduleText(
    val at: String,
    val runner: String,
    val allowed: String,
    val budget: String,
    val changes: String,
    val notice: String,
    val narrows: String,
    val unread: String,
    val template: String,
)

@Composable
private fun scheduleText() = ScheduleText(
    at = stringResource(R.string.programs_when),
    runner = stringResource(R.string.bot_agent_runs_on),
    allowed = stringResource(R.string.programs_allowed),
    budget = stringResource(R.string.programs_budget),
    changes = stringResource(R.string.programs_widens),
    notice = stringResource(R.string.programs_schedule_notice),
    narrows = stringResource(R.string.programs_narrows),
    unread = stringResource(R.string.programs_reach_unread),
    template = stringResource(R.string.programs_template),
)

private fun KitColumnScope.form(form: ScheduleForm, text: ScheduleText, actions: ScheduleActions, onOpen: (ScheduleOpen) -> Unit) {
    if (form.reachUnread) note(text.unread, key = "unread")
    title(text.at)
    block("every") { EveryChoice(form.time.everyId, actions::every) }
    group("time") { TimeRows(form, actions, onOpen) }
    title(text.runner)
    group("runners") {
        if (form.runners.isEmpty()) SentenceRow(stringResource(R.string.programs_no_runner))
        form.runners.forEach { runner ->
            KitRow(
                title = untrusted(runner.name),
                titleLines = KIT_WHOLE,
                supporting = runnerUnfitWords(runner.unfitId),
                end = KitEnd.Choice(runner.key == form.runner),
                enabled = runner.unfitId == Sdk.SidecarRunnerFits,
                onClick = { actions.runner(runner.key) },
            )
        }
    }
    title(text.allowed)
    group("reach") {
        ReachRow(R.string.programs_tools, form.reach.tools) { onOpen(ScheduleOpen.Reach(Sdk.SidecarScheduleReachTool)) }
        ReachRow(R.string.programs_recipients, form.reach.recipients) { onOpen(ScheduleOpen.Reach(Sdk.SidecarScheduleReachRecipient)) }
        ReachRow(R.string.programs_domains, form.reach.domains) { onOpen(ScheduleOpen.Reach(Sdk.SidecarScheduleReachDomain)) }
        ReachRow(R.string.programs_sites, form.reach.sites) { onOpen(ScheduleOpen.Reach(Sdk.SidecarScheduleReachSite)) }
        SentenceRow(stringResource(R.string.programs_allow_finish))
        KitRow(title = stringResource(R.string.programs_accept), end = KitEnd.Switch(form.allowsFinish, actions::allowsFinish))
        form.finishes.forEach { finish ->
            KitRow(
                title = untrusted(finish.branch),
                titleLines = KIT_WHOLE,
                supporting = kitFacts(untrusted(finish.repository), finishWords(finish)),
                end = KitEnd.Act(KitAction(stringResource(R.string.remove), danger = true) { actions.removeFinish(finish.key) }),
            )
        }
        if (form.allowsFinish) {
            KitRow(title = stringResource(R.string.programs_add_branch), end = KitEnd.Go(), onClick = { onOpen(ScheduleOpen.Finish) })
        }
    }
    title(text.budget)
    block("budget") {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            FormField(
                stringResource(R.string.programs_run_budget),
                form.runBudget,
                actions::runBudget,
                keyboard = KeyboardType.Decimal,
            )
            FormField(
                stringResource(R.string.programs_month_budget),
                form.monthBudget,
                actions::monthBudget,
                keyboard = KeyboardType.Decimal,
                note = if (Sdk.SidecarScheduleMonthUnderRun in form.problemIds) stringResource(R.string.programs_month_under_run) else null,
            )
        }
    }
    note(text.notice, key = "notice")
    // what is still open, beside the button that waits for it
    if (form.problemIds.isNotEmpty()) {
        block("needs") {
            val locale = LocalConfiguration.current.locales[0]
            val needs = form.problemIds.mapNotNull { scheduleNeed(it) }
            if (needs.isNotEmpty()) KitNote(stringResource(R.string.programs_still_needs, ListFormatter.getInstance(locale).format(needs)))
        }
    }
}

@Composable
internal fun EveryChoice(everyId: String, onEvery: (String) -> Unit) {
    KitChoice(
        options = listOf(
            KitOption(Sdk.SidecarScheduleDaily, stringResource(R.string.programs_daily)),
            KitOption(Sdk.SidecarScheduleWeekly, stringResource(R.string.programs_weekly)),
            KitOption(Sdk.SidecarScheduleHourly, stringResource(R.string.programs_hourly)),
            KitOption(Sdk.SidecarScheduleOnce, stringResource(R.string.programs_once)),
        ),
        selected = everyId,
        onSelect = onEvery,
    )
}

@Composable
private fun TimeRows(form: ScheduleForm, actions: ScheduleActions, onOpen: (ScheduleOpen) -> Unit) {
    val time = form.time
    val locale = LocalConfiguration.current.locales[0]
    when (time.everyId) {
        // a time the controls can't show: one of the four above replaces it
        "" -> SentenceRow(stringResource(R.string.programs_time_other))
        Sdk.SidecarScheduleHourly -> KitRow(
            title = stringResource(R.string.programs_hourly),
            end = KitEnd.Go(pluralStringResource(R.plurals.programs_every_hours, time.hours, time.hours)),
            onClick = { onOpen(ScheduleOpen.Hours) },
        )
        else -> {
            if (time.everyId == Sdk.SidecarScheduleWeekly) DayChips(time.days, locale, actions::day)
            if (time.everyId == Sdk.SidecarScheduleOnce) {
                KitRow(
                    title = stringResource(R.string.programs_date),
                    end = KitEnd.Go(scheduleDate(time.date, locale) ?: stringResource(R.string.none)),
                    onClick = { onOpen(ScheduleOpen.Date) },
                )
            }
            KitRow(
                title = stringResource(R.string.programs_time),
                end = KitEnd.Go(clockWords(time.hour, time.minute, locale)),
                onClick = { onOpen(ScheduleOpen.Time) },
            )
        }
    }
    if (time.everyId.isNotEmpty()) {
        KitRow(title = stringResource(R.string.programs_due), end = KitEnd.Switch(time.hasDue, actions::hasDue))
        if (time.hasDue && time.everyId == Sdk.SidecarScheduleHourly) {
            KitRow(
                title = stringResource(R.string.programs_due_within),
                end = KitEnd.Go(workDuration(time.dueMinutes * 60L, locale)),
                onClick = { onOpen(ScheduleOpen.DueMinutes) },
            )
        } else if (time.hasDue) {
            KitRow(
                title = stringResource(R.string.programs_due_by),
                end = KitEnd.Go(clockWords(time.dueHour, time.dueMinute, locale)),
                onClick = { onOpen(ScheduleOpen.DueTime) },
            )
        }
    }
    KitRow(title = stringResource(R.string.settings_calendar_zone), end = KitEnd.Value(time.zone))
    KitRow(
        title = stringResource(R.string.programs_catch),
        end = KitEnd.Go(workDuration(form.catchUpMinutes * 60, locale)),
        onClick = { onOpen(ScheduleOpen.CatchUp) },
    )
    KitRow(
        title = stringResource(R.string.programs_pause),
        end = KitEnd.Go(workDuration(form.pauseMinutes * 60, locale)),
        onClick = { onOpen(ScheduleOpen.Pause) },
    )
}

@Composable
private fun DayChips(days: List<String>, locale: Locale, onDay: (String, Boolean) -> Unit) {
    KitFilters(
        options = scheduleDays.mapIndexed { i, day -> KitOption(day, DayOfWeek.of(i + 1).getDisplayName(TextStyle.SHORT, locale)) },
        selected = days.toSet(),
        onToggle = { day -> onDay(day, day !in days) },
        modifier = Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.s),
    )
}

// as the sdk names them, in the order shown
private val scheduleDays = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")

@Composable
private fun ReachRow(title: Int, names: List<String>, onOpen: () -> Unit) {
    KitRow(
        title = stringResource(title),
        supporting = names.take(3).joinToString { untrusted(it) }.ifEmpty { null },
        end = KitEnd.Go(if (names.isEmpty()) stringResource(R.string.none) else kitCount(names.size)),
        onClick = onOpen,
    )
}

/** Why a device can't run a schedule; null where it can. */
@Composable
private fun runnerUnfitWords(unfitId: String): String? = when (unfitId) {
    Sdk.SidecarRunnerThisDevice -> stringResource(R.string.programs_runner_this)
    Sdk.SidecarRunnerNotLive -> stringResource(R.string.bot_agent_status_offline)
    Sdk.SidecarRunnerReadOnly -> stringResource(R.string.calendar_links_read_only)
    Sdk.SidecarRunnerTemporary -> stringResource(R.string.programs_runner_temporary)
    else -> null
}

@Composable
private fun finishWords(finish: ScheduleFinish): String? = kitFacts(
    stringResource(if (finish.practiceId == Sdk.SidecarFinishMerge) R.string.programs_merge else R.string.programs_pull_request),
    untrusted(finish.target),
    untrusted(finish.remote),
    untrusted(finish.destination),
)

/** What the form still needs, named as its own row is. */
@Composable
private fun scheduleNeed(problemId: String): String? = when (problemId) {
    Sdk.SidecarScheduleNeedsTime -> stringResource(R.string.programs_time)
    Sdk.SidecarScheduleNeedsRunner -> stringResource(R.string.device)
    Sdk.SidecarScheduleNeedsDays -> stringResource(R.string.programs_day)
    Sdk.SidecarScheduleNeedsDate -> stringResource(R.string.programs_date)
    Sdk.SidecarScheduleNeedsZone -> stringResource(R.string.settings_calendar_zone)
    Sdk.SidecarScheduleNeedsDue -> stringResource(R.string.programs_due_by)
    Sdk.SidecarScheduleNeedsRunBudget -> stringResource(R.string.programs_run_budget)
    Sdk.SidecarScheduleNeedsMonthBudget -> stringResource(R.string.programs_month_budget)
    Sdk.SidecarScheduleNeedsFinish -> stringResource(R.string.programs_branch)
    // said under its own field
    else -> null
}

/** "Weekly on Mon and Wed at 23:55, due by 00:20", with the zone beside it. */
@Composable
internal fun scheduleTimeWords(time: ScheduleTime): String {
    val locale = LocalConfiguration.current.locales[0]
    val at = clockWords(time.hour, time.minute, locale)
    val first = when (time.everyId) {
        Sdk.SidecarScheduleDaily -> stringResource(R.string.programs_daily_at, at)
        Sdk.SidecarScheduleWeekly -> {
            val days = scheduleDays.withIndex().filter { it.value in time.days }
                .map { DayOfWeek.of(it.index + 1).getDisplayName(TextStyle.SHORT, locale) }
            stringResource(R.string.programs_weekly_at, ListFormatter.getInstance(locale).format(days), at)
        }
        Sdk.SidecarScheduleHourly -> pluralStringResource(R.plurals.programs_every_hours, time.hours, time.hours)
        Sdk.SidecarScheduleOnce -> stringResource(R.string.programs_once_at, scheduleDate(time.date, locale) ?: time.date, at)
        else -> stringResource(R.string.programs_time_other)
    }
    val due = when {
        !time.hasDue -> null
        time.everyId == Sdk.SidecarScheduleHourly -> stringResource(R.string.programs_due_after, workDuration(time.dueMinutes * 60L, locale))
        else -> stringResource(R.string.bot_deadline_due, clockWords(time.dueHour, time.dueMinute, locale))
    }
    return kitFacts(first, due).orEmpty()
}

/** A time of day in the person's own way of writing it. */
@Composable
private fun clockWords(hour: Int, minute: Int, locale: Locale): String {
    val pattern = DateFormat.getBestDateTimePattern(locale, if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hm")
    return LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern(pattern).writtenIn(locale))
}

internal fun scheduleDate(date: String, locale: Locale): String? = runCatching { LocalDate.parse(date) }.getOrNull()
    ?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).writtenIn(locale))

// all of what the approval will allow: what is new first, then what is accepted by itself, then the terms whole
private fun KitColumnScope.terms(terms: ScheduleTerms, review: ReviewUi, text: ScheduleText, actions: ScheduleActions) {
    if (terms.narrows) note(text.narrows, key = "narrows")
    if (terms.widens.isNotEmpty()) {
        title(text.changes)
        rows(terms.widens.distinct(), key = { "widens:$it" }) { SentenceRow(untrusted(it)) }
    }
    reviewAsks(review, actions::review, actions::accept)
    title(text.at)
    group("when") {
        val locale = LocalConfiguration.current.locales[0]
        terms.time?.let { KitRow(title = scheduleTimeWords(it), supporting = it.zone) }
        KitRow(title = stringResource(R.string.bot_agent_runs_on), end = KitEnd.Value(untrusted(terms.runnerName)))
        KitRow(title = stringResource(R.string.programs_catch), end = KitEnd.Value(workDuration(terms.catchUpMinutes * 60, locale)))
        KitRow(title = stringResource(R.string.programs_pause), end = KitEnd.Value(workDuration(terms.pauseMinutes * 60, locale)))
    }
    terms.cheapest?.let { cheapest ->
        block("cheapest") {
            val locale = LocalConfiguration.current.locales[0]
            KitChoice(
                options = listOf(
                    KitOption(false, stringResource(R.string.programs_on_time)),
                    KitOption(
                        true,
                        stringResource(
                            R.string.programs_cheapest_by,
                            workDuration(cheapest.seconds, locale),
                            kitMoney(cheapest.savesNanoUsd, KitMoney.Balance, locale),
                        ),
                    ),
                ),
                selected = cheapest.on,
                onSelect = { actions.cheapest(review.version, it) },
            )
        }
    }
    title(text.budget)
    group("budgets") {
        val locale = LocalConfiguration.current.locales[0]
        KitRow(title = stringResource(R.string.programs_run_budget), end = KitEnd.Value(kitMoney(terms.runBudgetNanoUsd, KitMoney.Exact, locale)))
        KitRow(title = stringResource(R.string.programs_month_budget), end = KitEnd.Value(kitMoney(terms.monthBudgetNanoUsd, KitMoney.Exact, locale)))
        terms.agents.forEach { agent ->
            KitRow(
                title = untrusted(agent.name),
                titleLines = KIT_WHOLE,
                supporting = kitFacts(
                    untrusted(agent.model),
                    agent.label,
                    stringResource(R.string.templates_runner_reviewer, reviewerWord(agent)),
                    reviewerPrice(agent, locale),
                ),
            )
        }
    }
    title(text.allowed)
    group("allowed") { AllowedRows(terms) }
    terms.template?.let { template ->
        group("template") {
            val locale = LocalConfiguration.current.locales[0]
            KitRow(
                title = untrusted(template.id) + " " + untrusted(template.version),
                supporting = kitFacts(untrusted(template.repository), untrusted(template.prefix), *template.files.map(::untrusted).toTypedArray()),
            )
            if (template.draftModel.isNotEmpty()) {
                KitRow(
                    title = stringResource(R.string.templates_drafts),
                    supporting = kitFacts(untrusted(template.draftModel), template.draftLabel, stringResource(R.string.templates_draft_cost)),
                    end = KitEnd.Value(kitMoney(template.draftNanoUsd, KitMoney.Exact, locale)),
                )
            }
        }
        note(text.template, key = "template-note")
    }
    note(text.notice, key = "notice")
}

/** Each tool, address, site, calendar, connection and branch by its name: a name that isn't shown isn't allowed. */
@Composable
private fun AllowedRows(terms: ScheduleTerms) {
    val none = stringResource(R.string.none)

    @Composable
    fun names(title: Int, names: List<String>) = KitRow(
        title = stringResource(title),
        supporting = names.joinToString { untrusted(it) }.ifEmpty { none },
    )
    names(R.string.programs_tools, terms.reach.tools)
    names(R.string.programs_recipients, terms.reach.recipients)
    names(R.string.programs_domains, terms.reach.domains)
    names(R.string.programs_sites, terms.reach.sites)
    (terms.calendars + terms.connections).forEach { link ->
        KitRow(
            title = untrusted(link.label),
            titleLines = KIT_WHOLE,
            supporting = kitFacts(untrusted(link.link), untrusted(link.target), link.methods.joinToString()),
        )
    }
    terms.finishes.forEach { finish ->
        SentenceRow(kitFacts(untrusted(finish.repository), untrusted(finish.branch)).orEmpty(), finishWords(finish))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleSheets(open: ScheduleOpen?, form: ScheduleForm, badEntryId: String, actions: ScheduleActions, onDone: () -> Unit) {
    when (open) {
        null -> Unit
        ScheduleOpen.Time -> TimeSheet(stringResource(R.string.programs_time), form.time.hour, form.time.minute, onDone, actions::time)
        ScheduleOpen.DueTime -> TimeSheet(stringResource(R.string.programs_due_by), form.time.dueHour, form.time.dueMinute, onDone, actions::dueTime)
        ScheduleOpen.Date -> DateDialog(runCatching { LocalDate.parse(form.time.date) }.getOrNull(), onDone) { actions.date(it.toString()) }
        ScheduleOpen.Hours -> HoursSheet(form.hourChoices, form.time.hours, onDone, actions::hours)
        ScheduleOpen.DueMinutes ->
            PickSheet(R.string.programs_due_within, form.dueChoices, form.time.dueMinutes.toLong(), { minutesWords(it) }, onDone) {
                actions.dueMinutes(it.toInt())
            }
        ScheduleOpen.CatchUp ->
            PickSheet(R.string.programs_catch, form.catchUpChoices, form.catchUpMinutes, { minutesWords(it) }, onDone, actions::catchUp)
        ScheduleOpen.Pause ->
            PickSheet(R.string.programs_pause, form.pauseChoices, form.pauseMinutes, { minutesWords(it) }, onDone, actions::pause)
        is ScheduleOpen.Reach -> ReachSheet(open.kindId, form.reach, badEntryId == open.kindId, actions, onDone)
        ScheduleOpen.Finish -> FinishSheet(form.finishes.size, badEntryId == Sdk.SidecarScheduleNeedsFinish, actions, onDone)
    }
}

@Composable
private fun minutesWords(minutes: Long): String = workDuration(minutes * 60, LocalConfiguration.current.locales[0])

/** A day, answered as the calendar's own and no moment in some zone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateDialog(date: LocalDate?, onDone: () -> Unit, onDate: (LocalDate) -> Unit) {
    val picked = rememberDatePickerState(date?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDone,
        confirmButton = {
            KitButton(
                KitAction(stringResource(R.string.done), enabled = picked.selectedDateMillis != null) {
                    // the picker answers with the day in UTC
                    picked.selectedDateMillis?.let { onDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    onDone()
                },
                KitWeight.Text,
            )
        },
    ) { DatePicker(picked) }
}

/** One of a few lengths of time, taken at the tap. */
@Composable
private fun PickSheet(
    title: Int,
    choices: List<Long>,
    selected: Long,
    words: @Composable (Long) -> String,
    onDone: () -> Unit,
    onPick: (Long) -> Unit,
) {
    KitSheet(title = stringResource(title), onDismiss = onDone) {
        KitGroup {
            choices.forEach { choice ->
                KitRow(
                    title = words(choice),
                    end = KitEnd.Choice(choice == selected),
                    onClick = {
                        onPick(choice)
                        onDone()
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeSheet(title: String, hour: Int, minute: Int, onDone: () -> Unit, onTime: (Int, Int) -> Unit) {
    val picked = rememberTimePickerState(hour, minute, DateFormat.is24HourFormat(LocalContext.current))
    KitSheet(
        title = title,
        onDismiss = onDone,
        foot = {
            KitButton(
                KitAction(stringResource(R.string.done)) {
                    onTime(picked.hour, picked.minute)
                    onDone()
                },
                KitWeight.Primary,
                fill = true,
            )
        },
    ) { TimePicker(picked, Modifier.align(Alignment.CenterHorizontally)) }
}

/** The names of one kind a run may use or reach, each added and removed at once. */
@Composable
private fun ReachSheet(kindId: String, reach: ScheduleReach, bad: Boolean, actions: ScheduleActions, onDone: () -> Unit) {
    val (title, names) = when (kindId) {
        Sdk.SidecarScheduleReachTool -> R.string.programs_tools to reach.tools
        Sdk.SidecarScheduleReachRecipient -> R.string.programs_recipients to reach.recipients
        Sdk.SidecarScheduleReachDomain -> R.string.programs_domains to reach.domains
        else -> R.string.programs_sites to reach.sites
    }
    var typed by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    // a name that was taken shows below, so its field is free for the next
    var asked by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(names, asked) {
        if (asked.isNotEmpty() && asked in names) {
            asked = ""
            typed = TextFieldValue()
        }
    }
    KitSheet(title = stringResource(title), onDismiss = onDone) {
        URTextInput(
            value = typed,
            onValueChange = { typed = it },
            label = stringResource(title),
            isValid = !bad,
            supportingText = if (bad) stringResource(R.string.programs_bad_name) else null,
        )
        KitButton(
            KitAction(stringResource(R.string.add), enabled = typed.text.isNotBlank()) {
                asked = typed.text.trim()
                actions.addReach(kindId, asked)
            },
            KitWeight.Secondary,
        )
        if (names.isNotEmpty()) {
            KitGroup {
                names.forEach { name ->
                    KitRow(
                        title = untrusted(name),
                        titleLines = KIT_WHOLE,
                        end = KitEnd.Act(KitAction(stringResource(R.string.remove), danger = true) { actions.removeReach(kindId, name) }),
                    )
                }
            }
        }
    }
}

/** One branch a run may finish, and how it goes out. */
@Composable
private fun FinishSheet(count: Int, bad: Boolean, actions: ScheduleActions, onDone: () -> Unit) {
    var finish by remember { mutableStateOf(ScheduleFinish("", "", "", "", "origin", "", Sdk.SidecarFinishPullRequest)) }
    // one was added since the sheet opened: it is in the form behind it
    val opened = remember { count }
    LaunchedEffect(count) { if (opened < count) onDone() }
    KitSheet(
        title = stringResource(R.string.programs_add_branch),
        onDismiss = onDone,
        foot = {
            KitButton(KitAction(stringResource(R.string.add)) { actions.addFinish(finish) }, KitWeight.Primary, fill = true)
        },
    ) {
        KitChoice(
            options = listOf(
                KitOption(Sdk.SidecarFinishPullRequest, stringResource(R.string.programs_pull_request)),
                KitOption(Sdk.SidecarFinishMerge, stringResource(R.string.programs_merge)),
            ),
            selected = finish.practiceId,
            onSelect = { finish = finish.copy(practiceId = it) },
        )
        FormField(stringResource(R.string.programs_repository), finish.repository, { finish = finish.copy(repository = it.trim()) })
        FormField(stringResource(R.string.programs_branch), finish.branch, { finish = finish.copy(branch = it.trim()) })
        FormField(stringResource(R.string.programs_target), finish.target, { finish = finish.copy(target = it.trim()) })
        FormField(stringResource(R.string.programs_remote), finish.remote, { finish = finish.copy(remote = it.trim()) })
        FormField(stringResource(R.string.bridge_destination), finish.destination, { finish = finish.copy(destination = it.trim()) })
        if (bad) KitNote(stringResource(R.string.programs_bad_branch))
    }
}

/** A field whose text is the person's from its first letter on: what the sdk makes of it never moves the cursor. */
@Composable
internal fun FormField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    keyboard: KeyboardType = KeyboardType.Text,
    note: String? = null,
    maxLines: Int = 1,
) {
    var typed by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(value)) }
    URTextInput(
        value = typed,
        onValueChange = {
            val changed = it.text != typed.text
            typed = it
            if (changed) onChange(it.text)
        },
        label = label,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        isValid = note == null,
        supportingText = note,
        maxLines = maxLines,
    )
}

/** The day, the time or the hours of a schedule, where it has no more than those: a template's. */
@Composable
internal fun WhenRows(
    time: ScheduleTime,
    hourChoices: List<Long>,
    onDay: (String, Boolean) -> Unit,
    onTime: (Int, Int) -> Unit,
    onHours: (Int) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    var open by rememberSaveable { mutableStateOf(false) }
    if (time.everyId == Sdk.SidecarScheduleHourly) {
        KitRow(
            title = stringResource(R.string.programs_hourly),
            end = KitEnd.Go(pluralStringResource(R.plurals.programs_every_hours, time.hours, time.hours)),
            onClick = { open = true },
        )
        if (open) HoursSheet(hourChoices, time.hours, { open = false }, onHours)
        return
    }
    if (time.everyId == Sdk.SidecarScheduleWeekly) DayChips(time.days, locale, onDay)
    KitRow(
        title = stringResource(R.string.programs_time),
        end = KitEnd.Go(clockWords(time.hour, time.minute, locale)),
        onClick = { open = true },
    )
    if (open) TimeSheet(stringResource(R.string.programs_time), time.hour, time.minute, { open = false }, onTime)
}

@Composable
private fun HoursSheet(choices: List<Long>, hours: Int, onDone: () -> Unit, onHours: (Int) -> Unit) {
    PickSheet(
        R.string.programs_hourly,
        choices,
        hours.toLong(),
        { pluralStringResource(R.plurals.programs_every_hours, it.toInt(), it.toInt()) },
        onDone,
    ) { onHours(it.toInt()) }
}
