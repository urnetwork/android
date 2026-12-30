package com.bringyour.network.ui.bot.run

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import com.bringyour.network.R
import com.bringyour.network.ui.bot.files.BotFileCard
import com.bringyour.network.ui.bot.files.BotFileDetails
import com.bringyour.network.ui.bot.programs.waitedWords
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChip
import com.bringyour.network.ui.kit.KitCodeText
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitHeldMenu
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitPillLine
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSpinner
import com.bringyour.network.ui.kit.KitTabText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindowState
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.writtenText
import com.bringyour.network.ui.settings.approvals.ApprovalPageParts
import com.bringyour.network.ui.settings.privacy.RunErase
import com.bringyour.network.ui.settings.privacy.RunSelectableText
import com.bringyour.network.ui.settings.privacy.erase.RecordEraseRoute
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import java.text.NumberFormat

/** What a row of the transcript opens. A row without one shows no way there. */
internal interface BotThreadLinks {
    // a search result's https page, in the person's browser
    fun link(url: String) = Unit
    // the whole output of a tool, from its row's key
    fun output(rowKey: String) = Unit
    // something the run left open (T35)
    fun leftOpen(itemKey: String) = Unit
    // the plan (T25)
    fun plan() = Unit
    // to the card of a call of this thread, null where that isn't there any more
    fun call(callId: String): (() -> Unit)? = null
    // to stop one job of this thread, null where none can be
    fun job(jobId: String): BotJobStop? = null
    // the model's sheet, for another try with a stronger one
    fun model() = Unit
    // the calendars' page, null where this device can't open it
    val calendars: (() -> Unit)? get() = null
    // the cards of events that an agent proposed, null where none can be opened
    val offers: BotCalendarOffers? get() = null
    // the other device that a joined session runs on, "" for one that runs here
    val device: String get() = ""
    // the files that an answer names, null where no file can be read here
    val files: BotThreadFiles? get() = null
    // the page that asks before it erases a message of the record
    val erase: ((RecordEraseRoute) -> Unit)? get() = null
    // the sheet of a message that a removed device erased, by its entries' ids
    val reviewHidden: ((String) -> Unit)? get() = null
}

/** These links, and the way to a call's card for as long as [rows] have it. */
@Composable
internal fun rememberCallLinks(links: BotThreadLinks, state: KitWindowState, rows: List<BotThreadRow>): BotThreadLinks {
    val shown by rememberUpdatedState(rows)
    return remember(links, state) {
        object : BotThreadLinks by links {
            override fun call(callId: String): (() -> Unit)? {
                val card = shown.lastOrNull { (it.part as? BotThreadTool)?.callId == callId && callId.isNotEmpty() } ?: return null
                return { state.show(card.key) }
            }
        }
    }
}

/** The files that an answer names (T43), and the editor they open in. */
internal interface BotThreadFiles {
    // what was found for this text before, which shows until it is read again
    fun known(text: String): List<BotNamedFile>
    suspend fun named(text: String): List<BotNamedFile>
    fun open(path: String)
}

/** A file named in an answer. Its [card] shows where the path stands on a line of its own. */
@Immutable
internal data class BotNamedFile(val path: String, val card: BotFileCard? = null)

/** The words of the disclosure a web search names, from the signed policy. Null where they aren't read, and then no result shows. */
internal fun interface BotDisclosureWords {
    fun line(id: String): String?

    // a row shows that names it
    fun read(id: String) = Unit
}

/**
 * One row of a run's transcript (T1), its [text] beside it. All of it is
 * someone else's words, so it is never read as markup; what the app says is
 * from the row's kind and states.
 */
@Composable
internal fun BotThreadRowContent(row: BotThreadRow, text: String, links: BotThreadLinks, disclosures: BotDisclosureWords) {
    val ask = links.erase
    val erase = remember(ask, row.runId, row.entryIds) {
        if (ask == null || row.entryIds.isEmpty()) null else ({ ask(RecordEraseRoute(runId = row.runId, entryIds = row.entryIds)) })
    }
    val words = stringResource(R.string.record_erase_menu)
    // a text that can be selected has it in its selection's menu
    val selects = row.part == null && !row.writing && row.gone.isEmpty() && row.kind != Sdk.SidecarThreadThinking
    // no row is marked for the eye; a screen reader is told on the row itself
    val unchecked = if (row.notChecked) stringResource(R.string.thread_not_checked_part) else null
    val place = Modifier.padding(top = gapOver(row)).let { if (unchecked == null) it else it.semantics(mergeDescendants = true) { stateDescription = unchecked } }
    RunErase(erase.takeIf { selects }) {
        KitHeldMenu(if (erase == null || selects) emptyList() else listOf(KitAction(words, danger = true, onClick = erase)), words, place) {
            RowContent(row, text, links, disclosures)
        }
    }
}

// text that goes on stands at the row it goes on from, and a line about what is over it nearer than the next thing
private fun gapOver(row: BotThreadRow): Dp = when {
    row.continues -> KitSpace.none
    row.part is BotThreadStatus || row.part is BotThreadLine -> KitSpace.s
    else -> KitSpace.m
}

@Composable
private fun RowContent(row: BotThreadRow, text: String, links: BotThreadLinks, disclosures: BotDisclosureWords) {
    if (row.gone.isNotEmpty()) {
        // hidden keeps its text until the person erases it, with the thread's own Erase on this row
        KitNote(
            if (row.gone == Sdk.SidecarThreadGoneHidden) stringResource(R.string.thread_gone_hidden, pageName(row.goneDevice)) else goneWords(row.gone),
        )
        val review = links.reviewHidden
        if (review != null && row.gone == Sdk.SidecarThreadGoneHidden && row.entryIds.isNotEmpty()) {
            KitButton(KitAction(stringResource(R.string.thread_gone_hidden_review)) { review(row.entryIds) }, KitWeight.Text)
        }
        return
    }
    when (val part = row.part) {
        is BotThreadTool -> ToolRow(row.key, part, text, links, disclosures)
        is BotThreadStatus -> StatusRow(part)
        is BotThreadApproval -> ApprovalRow(part)
        is BotThreadRequest -> RequestRow(part)
        is BotThreadPlan -> PlanRow(part, links::plan)
        is BotThreadReview -> ReviewRow(part)
        is BotThreadResult -> ResultRow(part, links)
        is BotThreadLine -> if (part.what == Sdk.SidecarThreadLinePlanCut) CutRow(part, row.untrusted, links::plan) else LineRow(part, row.untrusted, links)
        null -> when (row.kind) {
            Sdk.SidecarThreadUser -> PromptRow(row, text)
            Sdk.SidecarThreadThinking -> ThinkingRow(row, text)
            else -> AnswerRow(row, text, links.files)
        }
    }
}

// the person's own words stand out by their mark and weight; a program's or another agent's say what they are
@Composable
private fun PromptRow(row: BotThreadRow, text: String) {
    if (row.guest) return GuestRow(row, text)
    Row(horizontalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        Text(if (row.continues) " " else "›", style = KitType.body, color = BlueMedium, fontWeight = KitType.strong)
        val style = KitType.body
        RunSelectableText(text, if (row.person) TextPrimary else TextMuted, style, Modifier.weight(1f, fill = false))
    }
}

// another person's words, as text alone: whose they are stands over them, and never the person's own mark
@Composable
private fun GuestRow(row: BotThreadRow, text: String) = Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
    if (!row.continues) {
        KitNote(if (row.guestName.isEmpty()) stringResource(R.string.agent_access_from_teammate) else stringResource(R.string.agent_access_from, pageAddress(row.guestName)))
    }
    RunSelectableText(text, TextMuted, KitType.body)
}

@Composable
private fun AnswerRow(row: BotThreadRow, text: String, files: BotThreadFiles?) {
    if (text.isEmpty() && row.writing) {
        KitSpinner(stringResource(R.string.bot_work_working))
        return
    }
    // what still grows is plain text: a selection in it would not hold
    if (row.writing) {
        Text(text, style = KitType.body.merge(writtenText), color = TextPrimary)
        return
    }
    if (files == null) {
        RunSelectableText(text, TextPrimary, KitType.body)
        return
    }
    val named by produceState(files.known(text), files, text) { value = files.named(text) }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        RunSelectableText(text, TextPrimary, KitType.body)
        if (named.isNotEmpty()) {
            KitGroup {
                named.forEach { file ->
                    val open = { files.open(file.path) }
                    if (file.card == null) KitRow(title = file.path, end = KitEnd.Go(), onClick = open) else BotFileDetails(file.card, onOpen = open)
                }
            }
        }
    }
}

/** What the model thought: its last lines while it writes, its first ones after, the rest with a tap. */
@Composable
private fun ThinkingRow(row: BotThreadRow, text: String) {
    val folded = remember(text, row.writing) { foldLines(text, THINKING_LINES, fromEnd = row.writing) }
    var open by rememberSaveable(row.key) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().expands(folded != null, open) { open = !open }) {
        if (!row.continues) Text(stringResource(R.string.bot_run_thinking), style = KitType.detail, color = TextMuted)
        Text(if (open || folded == null) text.trimEnd() else folded, style = KitType.detail.merge(writtenText), color = TextFaint)
    }
}

/** A call: its name, what it was called with, how it stands; under that the end of its output, or what an edit changed. */
@Composable
private fun ToolRow(key: String, tool: BotThreadTool, output: String, links: BotThreadLinks, disclosures: BotDisclosureWords) {
    var open by rememberSaveable(key) { mutableStateOf(false) }
    val lines = tool.diff?.lines.orEmpty()
    val folded = remember(output) { foldLines(output, OUTPUT_LINES, fromEnd = true) }
    val disclosureId = tool.search?.disclosureId.orEmpty()
    val disclosure = if (disclosureId.isEmpty()) null else disclosures.line(disclosureId)
    if (disclosureId.isNotEmpty()) LaunchedEffect(disclosureId, disclosures) { disclosures.read(disclosureId) }
    val expands = if (lines.isEmpty()) folded != null else OUTPUT_LINES < lines.size
    KitGroup {
        Column(
            Modifier.fillMaxWidth().expands(expands && tool.search == null, open) { open = !open }.padding(horizontal = KitSpace.edge, vertical = KitSpace.m),
            verticalArrangement = Arrangement.spacedBy(KitSpace.xs),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                Text(callWords(tool), Modifier.weight(1f), style = KitType.command, color = TextPrimary, maxLines = if (open) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis)
                ToolState(tool)
            }
            tool.mail?.let { MailRead(it) }
            toolLine(tool, links.device)?.let { Text(it, style = KitType.detail, color = TextMuted) }
            tool.diff?.let { diff ->
                KitTabText(remember(lines, open) { diffWords(lines, open) }, KitType.command, TextMuted)
                if (open && 0 < diff.omittedLineCount) Text("…", style = KitType.code, color = TextFaint)
            }
            // the reason above takes the place of what the tool said, which is meant for the agent
            if (tool.diff == null && tool.search == null && output.isNotBlank() && tool.needs != "private_input_not_here") {
                RunSelectableText(if (open || folded == null) output.trimEnd() else folded, TextMuted, KitType.command)
            }
        }
        BotJobStopRow(tool, links)
        tool.notAdded?.let { NotAdded(it, links) }
        // a search shows what it found only with who saw it: its provider and tier, or from an older core the words the person accepted
        if (tool.search != null && (tool.search.providerName.isNotEmpty() || disclosure != null)) SearchResults(tool.search, disclosure, links)
        if (open && tool.canReadOutput && 0 < tool.omittedLineCount) {
            KitRow(title = stringResource(R.string.bot_agents_show_all), end = KitEnd.Go(), onClick = { links.output(key) })
        }
    }
}

/** Whose inbox it is in, by its address in EVS, then the sender and the subject: a message's id says nothing to a person. */
@Composable
private fun MailRead(mail: BotThreadMail) {
    if (mail.address.isNotEmpty()) Text(pageAddress("ur://mail/" + mail.address), style = KitType.command, color = TextMuted)
    kitFacts(pageName(mail.sender), pageName(mail.subject))?.let { Text(it, style = KitType.command, color = TextPrimary) }
}

/** What a call to add events came to where no linked calendar took them: each event with Add and No, or their names where there are no cards. */
@Composable
private fun NotAdded(events: BotThreadNotAdded, links: BotThreadLinks) {
    val offers = links.offers
    Column(
        Modifier.fillMaxWidth().padding(horizontal = KitSpace.edge, vertical = KitSpace.s),
        verticalArrangement = Arrangement.spacedBy(KitSpace.xs),
    ) {
        Text(stringResource(R.string.calendar_not_added), style = KitType.detail, color = TextPrimary)
        if (events.offer.isNotEmpty() || events.titles.isNotEmpty()) Text(stringResource(R.string.calendar_not_added_proposed), style = KitType.caption, color = TextMuted)
        if (events.offer.isEmpty() || offers == null) ProposedTitles(events) else CalendarOffer(offers, events.offer) { ProposedTitles(events) }
    }
    val onCalendars = links.calendars
    if (onCalendars != null) KitRow(title = stringResource(R.string.calendar_links_title), end = KitEnd.Go(), onClick = onCalendars)
}

@Composable
private fun ProposedTitles(events: BotThreadNotAdded) {
    val titles = events.titles.take(PROPOSED_EVENTS)
    titles.forEach { Text(it, style = KitType.detail.merge(writtenText), color = TextPrimary) }
    val more = (events.count - titles.size).toInt()
    if (titles.isNotEmpty() && 0 < more) Text(pluralStringResource(R.plurals.bridge_holds_more, more, more), style = KitType.detail, color = TextMuted)
}

@Composable
private fun callWords(tool: BotThreadTool): AnnotatedString {
    val name = BlueMedium
    val summary = if (tool.mail == null) tool.summary else ""
    return remember(tool.name, summary, name) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = name)) { append(tool.name) }
            if (summary.isNotEmpty()) append("  " + summary)
        }
    }
}

@Composable
private fun ToolState(tool: BotThreadTool) {
    when (tool.state) {
        Sdk.SidecarThreadToolRunning -> KitSpinner(stringResource(R.string.bot_run_tool_running))
        Sdk.SidecarThreadToolFailed -> Text(stringResource(R.string.bot_run_tool_failed), style = KitType.detail, color = Red)
        Sdk.SidecarThreadToolDone -> if (SHOWN_MILLIS <= tool.durationMillis) {
            val seconds = NumberFormat.getInstance(LocalConfiguration.current.locales[0]).apply { maximumFractionDigits = 1 }
            Text(stringResource(R.string.bot_run_duration, seconds.format(tool.durationMillis / 1000.0)), style = KitType.detail, color = TextMuted)
        }
        else -> KitChip(
            stringResource(
                when (tool.state) {
                    Sdk.SidecarThreadToolBackground -> R.string.bot_run_tool_background
                    Sdk.SidecarThreadToolQueued -> R.string.attached_queued
                    Sdk.SidecarThreadToolParked -> R.string.bot_wait_parked
                    else -> R.string.bot_run_stopped
                },
            ),
        )
    }
}

/** What stands under a call: the size of an edit, and what a parked call waits for. */
@Composable
private fun toolLine(tool: BotThreadTool, device: String): String? = kitFacts(
    tool.diff?.let { "+${kitCount(it.addedCount)} −${kitCount(it.removedCount)}" },
    listOfNotNull(
        needsWords(tool, device),
        if (tool.state == Sdk.SidecarThreadToolParked) stringResource(R.string.bot_run_carries_on) else null,
    ).joinToString(" "),
    tool.parkedOutcome.takeIf { it.isNotEmpty() }?.let { outcomeWords(it) },
)

// null where the agent's device didn't say, or says something this build has no words for
@Composable
private fun needsWords(tool: BotThreadTool, device: String): String? = when (tool.needs) {
    "approval" -> stringResource(R.string.bot_run_needs_approval)
    "private_input" -> if (device.isEmpty()) stringResource(R.string.bot_run_needs_private_input) else stringResource(R.string.bot_run_needs_private_input_on, pageName(device))
    "private_input_not_here" -> stringResource(R.string.bot_run_needs_private_input_not_here)
    "file" -> if (tool.needsOf.isEmpty()) null else stringResource(R.string.bot_run_needs_file, pageAddress(tool.needsOf))
    "disclosure" -> stringResource(R.string.bot_run_needs_disclosure)
    "connection" -> stringResource(R.string.bot_run_needs_connection)
    "confirmation" -> stringResource(R.string.bot_run_needs_confirmation)
    else -> null
}

@Composable
private fun outcomeWords(outcome: String): String = stringResource(
    when (outcome) {
        "ran" -> R.string.bot_run_approved
        "changed" -> R.string.bot_run_approval_changed
        "refused", "denied" -> R.string.bot_run_denied
        else -> R.string.bot_run_approval_closed
    },
)

private fun diffWords(lines: List<BotThreadDiffLine>, open: Boolean): AnnotatedString = buildAnnotatedString {
    (if (open) lines else lines.take(OUTPUT_LINES)).forEachIndexed { index, line ->
        if (0 < index) append('\n')
        val color = if (line.added) Green else if (line.removed) Red else null
        if (color == null) append(line.text) else withStyle(SpanStyle(color = color)) { append(line.text) }
    }
}

@Composable
private fun SearchResults(search: BotThreadSearch, disclosure: String?, links: BotThreadLinks) {
    search.results.forEach { result ->
        KitRow(
            title = result.title.ifEmpty { result.url },
            supporting = listOf(result.site, result.excerpt).filter { it.isNotBlank() }.joinToString("\n"),
            supportingLines = 3,
            end = if (result.url.isEmpty()) KitEnd.None else KitEnd.Go(),
            onClick = if (result.url.isEmpty()) null else ({ links.link(result.url) }),
        )
    }
    val cost = if (0 < search.nanoUsd) price(search.nanoUsd) else null
    val inset = Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.s)
    if (search.providerName.isEmpty()) KitNote(kitFacts(disclosure, cost).orEmpty(), inset) else KitPillLine(pageName(search.providerName), tierPill(search.tierId), inset, after = cost)
    // a second company may have read the search, so this is never left out nor folded
    search.passedOver.forEach { passed ->
        KitNote(stringResource(searchPassedWords(passed.reasonId), pageName(passed.providerName), pageName(search.providerName)), inset)
    }
}

/** Why a search went on to the next company. A reason that this build doesn't know is that the first didn't answer. */
@StringRes
internal fun searchPassedWords(reasonId: String): Int = when (reasonId) {
    Sdk.SidecarThreadSearchPassedRefused -> R.string.thread_search_passed_refused
    Sdk.SidecarThreadSearchPassedRateLimited -> R.string.thread_search_passed_busy
    Sdk.SidecarThreadSearchPassedPrice, Sdk.SidecarThreadSearchPassedPayee -> R.string.thread_search_passed_payment
    Sdk.SidecarThreadSearchPassedClosed -> R.string.thread_search_passed_closed
    else -> R.string.thread_search_passed_unavailable
}

/** After each answer: its model with the tier that the call had, what it cost and what the run did. A tap says who ran it and what was checked. */
@Composable
private fun StatusRow(status: BotThreadStatus) {
    val pill = tierPill(status.tierId)
    val checked = modelSeenWords(status.label)
    val more = if (pill == null) null else kitFacts(pageName(status.providerName).ifEmpty { null }, status.holder, checked)
    var open by rememberSaveable { mutableStateOf(false) }
    val words = kitFacts(
        if (pill == null) kitFacts(status.model, checked) else null,
        if (0 < status.nanoUsd) stringResource(R.string.bot_run_cost_answer, price(status.nanoUsd)) else null,
        if (0 < status.runNanoUsd) stringResource(R.string.bot_run_cost_run, price(status.runNanoUsd)) else null,
        if (0 < status.mentorCount) stringResource(R.string.amp_mentor_count, status.mentorCount) else null,
        if (0 < status.mentorNanoUsd) price(status.mentorNanoUsd) else null,
        if (1 < status.attempt) stringResource(R.string.amp_attempt, status.attempt) else null,
    )
    if (pill == null) {
        if (words != null) Text(words, style = KitType.detail, color = TextFaint)
        return
    }
    Column(Modifier.fillMaxWidth().expands(more != null, open) { open = !open }, verticalArrangement = Arrangement.Center) {
        KitPillLine(status.model, pill, after = words, color = TextFaint)
        if (open && more != null) Text(more, style = KitType.detail, color = TextFaint)
    }
}

/** An approval that was decided, at the place it was asked. The ones that wait stand over the composer. */
@Composable
private fun ApprovalRow(approval: BotThreadApproval) {
    val outcome = stringResource(
        when {
            approval.changed -> R.string.bot_run_approval_changed
            approval.automatic -> R.string.bot_run_approved_auto
            approval.state == "approved" -> R.string.bot_run_approved
            approval.state == "denied" -> R.string.bot_run_denied
            approval.state.isEmpty() -> R.string.bot_run_approval_title
            else -> R.string.bot_run_approval_closed
        },
    )
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
        Text(kitFacts(outcome, approval.note).orEmpty(), style = KitType.detail, color = TextMuted)
        if (approval.tainted) Text(stringResource(R.string.private_outside), style = KitType.detail, color = Amber)
        if (approval.page.worded) {
            ApprovalPageParts(approval.page, approval.text)
        } else {
            SelectionContainer { KitCodeText(approval.text, style = KitType.code, color = TextMuted) }
        }
        if (approval.shortened) Text("…", style = KitType.code, color = TextFaint)
    }
}

@Composable
private fun RequestRow(request: BotThreadRequest) {
    val answered = if (request.closed) stringResource(R.string.bot_run_request_answered) else null
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
        // the harness's own title is English, for a log
        val ofSettings = request.purpose == Sdk.SidecarRunPurposeSettings
        val title = when {
            ofSettings -> stringResource(R.string.settings_confirm_run_title)
            request.purpose == Sdk.SidecarRunPurposeModelFailure -> stringResource(R.string.bot_run_model_stopped_unnamed)
            else -> request.title
        }
        Text(kitFacts(title, answered).orEmpty(), style = KitType.detail, color = TextMuted)
        // that one's message is a terminal's
        if (request.message.isNotEmpty() && !ofSettings) Text(request.message, style = KitType.detail.merge(writtenText), color = TextFaint)
        if (request.maybeCharged) Text(stringResource(R.string.bot_run_maybe_charged), style = KitType.detail, color = TextFaint)
    }
}

/** What changed in the plan, which opens it. */
@Composable
private fun PlanRow(plan: BotThreadPlan, onOpen: () -> Unit) {
    val counts = kitFacts(
        if (0 < plan.totalStepCount) stringResource(R.string.bot_work_of, plan.doneCount, plan.totalStepCount) else null,
        countWords(R.plurals.bot_work_added, plan.addedCount),
        countWords(R.plurals.bot_work_failed, plan.failedCount),
        countWords(R.plurals.bot_work_blocked, plan.blockedCount),
        countWords(R.plurals.bot_work_skipped, plan.skippedCount),
        if (1 < plan.togetherCount) stringResource(R.string.plan_simultaneous, plan.togetherCount) else null,
    )
    KitGroup {
        KitRow(
            title = plan.goal.takeIf { plan.newGoal && it.isNotEmpty() } ?: stringResource(R.string.bot_work_plan_updated),
            supporting = kitFacts(if (plan.newGoal) stringResource(R.string.bot_work_new_goal) else null, counts),
            end = KitEnd.Go(),
            onClickLabel = stringResource(R.string.bot_work_open_plan),
            onClick = onOpen,
        )
        plan.steps.forEach { step ->
            KitRow(title = step.title, supporting = step.note.ifEmpty { null }, supportingLines = 2, end = KitEnd.Value(stepWords(step.state)))
        }
    }
}

/** A step that left the first pass, and why, whole: a change of the plan, which it opens. */
@Composable
private fun CutRow(cut: BotThreadLine, untrusted: Boolean, onOpen: () -> Unit) {
    KitGroup {
        KitRow(
            title = stringResource(R.string.bot_deadline_cut, cut.text),
            titleLines = KIT_WHOLE,
            supporting = kitFacts(if (untrusted) stringResource(R.string.bot_run_untrusted_text) else null, cut.detail),
            end = KitEnd.Go(),
            onClickLabel = stringResource(R.string.bot_work_open_plan),
            onClick = onOpen,
        )
    }
}

@Composable
private fun countWords(id: Int, count: Long): String? = if (count <= 0) null else pluralStringResource(id, count.toInt(), count)

@Composable
private fun stepWords(state: String): String = stringResource(
    when (state) {
        "doing" -> R.string.bot_work_step_doing
        "done" -> R.string.bot_work_step_done
        "failed" -> R.string.bot_work_step_failed
        "skipped" -> R.string.bot_work_step_skipped
        "blocked" -> R.string.bot_work_step_blocked
        else -> R.string.bot_work_step_todo
    },
)

/** The independent review of a delivery (T69), whole: only the request that waits can answer it. */
@Composable
private fun ReviewRow(review: BotThreadReview) {
    val severity = when (review.severity) {
        "minor" -> stringResource(R.string.delivery_review_minor)
        "major" -> stringResource(R.string.delivery_review_major)
        "blocker" -> stringResource(R.string.delivery_review_blocker)
        else -> null
    }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        KitGroup {
            KitRow(
                title = stringResource(if (review.passed) R.string.delivery_review_passed else R.string.delivery_review_failed),
                supporting = kitFacts(review.model, stringResource(R.string.delivery_review_check), price(review.nanoUsd)),
                end = if (severity == null) KitEnd.None else KitEnd.Chip(severity, if (review.passed) KitTone.Neutral else KitTone.Danger),
            )
            review.reasons.forEach { KitRow(title = it.criterion, titleLines = KIT_WHOLE, supporting = listOf(it.finding, it.evidence).filter(String::isNotBlank).joinToString("\n")) }
        }
        if (review.reasons.isNotEmpty()) KitNote(stringResource(R.string.delivery_review_reading))
    }
}

/** What a run came to: whether it was checked, its tries, what it left open and what it keeps for later runs. */
@Composable
private fun ResultRow(result: BotThreadResult, links: BotThreadLinks) {
    var open by rememberSaveable { mutableStateOf(false) }
    val more = result.checkDetail.isNotEmpty() || result.attempts.isNotEmpty() || result.leftOpen.isNotEmpty() || result.remembered.isNotEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        KitGroup {
            KitRow(
                title = stringResource(
                    when (result.check) {
                        "passed" -> R.string.amp_checked
                        "failed" -> R.string.amp_failed
                        else -> R.string.amp_unchecked
                    },
                ),
                supporting = result.checkDetail,
                supportingLines = if (open) Int.MAX_VALUE else 1,
                onClick = if (more) ({ open = !open }) else null,
            )
            if (open) {
                result.attempts.forEach {
                    KitRow(title = stringResource(R.string.amp_attempt, it.index), supporting = it.status, end = KitEnd.Value(price(it.nanoUsd)))
                }
                result.remembered.forEach { KitRow(title = it.text, titleLines = KIT_WHOLE, supporting = stringResource(R.string.amp_memory)) }
            }
        }
        if (result.leftOpen.isNotEmpty()) {
            KitSectionTitle(stringResource(R.string.amp_left_open))
            KitGroup {
                result.leftOpen.forEach { item ->
                    KitRow(
                        title = item.title,
                        supporting = kitFacts(if (item.untrusted) stringResource(R.string.bot_run_untrusted_text) else null, item.why),
                        end = if (item.canPreview) KitEnd.Go() else KitEnd.None,
                        onClick = if (item.canPreview) ({ links.leftOpen(item.id) }) else null,
                    )
                }
            }
        }
        if (result.canRetry) KitButton(KitAction(stringResource(R.string.amp_retry_model), onClick = links::model), KitWeight.Secondary)
    }
}

@Composable
private fun LineRow(line: BotThreadLine, untrusted: Boolean, links: BotThreadLinks) {
    val failed = line.what == Sdk.SidecarThreadLineFailed || line.what == Sdk.SidecarThreadLineCompactFailed
    val warns = line.what == Sdk.SidecarThreadLinePickWarning || line.what == Sdk.SidecarThreadLinePlanLimit ||
        line.what == Sdk.SidecarThreadLineNotesNotStored
    val words = lineWords(line) ?: return
    if (line.what == Sdk.SidecarThreadLineWaited) {
        // a sentence of ours alone: nothing of what the core says of it shows
        val go = links.call(line.detail)
        Text(
            words,
            if (go == null) Modifier else Modifier.clickable(role = Role.Button, onClick = go).heightIn(min = KitSpace.target).wrapContentHeight(),
            style = KitType.detail, color = if (go == null) TextMuted else BlueMedium,
        )
        return
    }
    Column {
        Text(
            kitFacts(words, if (untrusted) stringResource(R.string.bot_run_untrusted_text) else null).orEmpty(),
            style = KitType.detail,
            color = if (failed) Red else if (warns) Amber else TextMuted,
        )
        // why a run or a compacting failed is the core's own text, for a log: a cause that this build knows has a sentence
        threadFailedWords(line.failedId)?.let { Text(stringResource(it), style = KitType.detail, color = TextPrimary) }
        val text = if (line.what == Sdk.SidecarThreadLineProblem) line.text else ""
        if (text.isNotEmpty()) RunSelectableText(text, TextPrimary, KitType.detail)
    }
}

/** Who sees what is sent to a model, a Sdk.SidecarBotModelSeen* value, as the label of its evidence. */
internal fun seenLabel(seen: String): String = when (seen) {
    Sdk.SidecarBotModelSeenDevice -> "local"
    Sdk.SidecarBotModelSeenTee -> "A1"
    Sdk.SidecarBotModelSeenTrusted -> "AP"
    Sdk.SidecarBotModelSeenProvider -> "none"
    else -> ""
}

/** How a model's answer was protected, from its attestation's label. Null for not known. */
@Composable
internal fun modelSeenWords(label: String): String? = when (label) {
    "local" -> stringResource(R.string.bot_run_badge_local)
    "A1", "A2" -> stringResource(R.string.bot_run_badge_tee)
    "AP" -> stringResource(R.string.bot_run_badge_provider)
    "none" -> stringResource(R.string.bot_run_badge_none)
    else -> null
}

@Composable
internal fun price(nanoUsd: Long): String = kitMoney(nanoUsd, KitMoney.Price, LocalConfiguration.current.locales[0])

/** "20 sec", "4 min". */
@Composable
internal fun waitWords(millis: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(millis / 1000, locale) {
        val measure = if (millis < 60_000) Measure(millis / 1000, MeasureUnit.SECOND) else Measure(millis / 60_000, MeasureUnit.MINUTE)
        MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT).format(measure)
    }
}

/** Why a run ended on an error, an Sdk.SidecarThreadFailed* value. Null for a cause this build doesn't know. */
internal fun threadFailedWords(id: String): Int? = when (id) {
    Sdk.SidecarThreadFailedPlanNotAllowed, Sdk.SidecarThreadFailedModelRefused -> R.string.bot_run_failed_model
    Sdk.SidecarThreadFailedPlanLimit -> R.string.bot_run_failed_plan_limit
    Sdk.SidecarThreadFailedInsufficientQuota -> R.string.bot_run_failed_credit
    Sdk.SidecarThreadFailedCapacity -> R.string.bot_run_failed_busy
    Sdk.SidecarThreadFailedPaused -> R.string.bot_run_failed_paused
    Sdk.SidecarThreadFailedContextLength -> R.string.bot_run_failed_long
    Sdk.SidecarThreadFailedEngineFailed, Sdk.SidecarThreadFailedEgressUnavailable -> R.string.bot_run_failed_engine
    Sdk.SidecarThreadFailedDisclosureRequired -> R.string.bot_run_failed_disclosure
    Sdk.SidecarThreadFailedTeeUnverified -> R.string.bot_run_failed_unproved
    // a model that may not get what the session read
    Sdk.SidecarThreadFailedServiceModel -> R.string.bot_run_failed_limited
    else -> null
}

// a line this build has no words for shows nothing: a newer core's, whose meaning isn't known here
@Composable
private fun lineWords(line: BotThreadLine): String? = when (line.what) {
    Sdk.SidecarThreadLinePickWarning -> line.text
    Sdk.SidecarThreadLineCompacting -> stringResource(R.string.bot_run_compacting)
    Sdk.SidecarThreadLineCompacted -> stringResource(R.string.bot_run_compacted, line.first, line.second)
    Sdk.SidecarThreadLineCompactFailed -> stringResource(R.string.bot_run_compact_failed)
    Sdk.SidecarThreadLineAborted -> stringResource(R.string.bot_run_stopped)
    Sdk.SidecarThreadLineProblem -> stringResource(R.string.bot_run_problem_reported)
    Sdk.SidecarThreadLineWaited -> waitedWords(line.waitCause, waitWords(line.first))
    Sdk.SidecarThreadLineFailed -> stringResource(R.string.bot_run_run_failed)
    Sdk.SidecarThreadLineRetrying -> stringResource(R.string.bot_run_retrying, line.first, line.second)
    Sdk.SidecarThreadLineSpawned ->
        // the device or cloud computer it runs on, where that isn't this one
        if (line.detail.isEmpty()) stringResource(R.string.bot_run_spawned, line.text) else stringResource(R.string.bot_run_spawned_on, line.text, line.detail)
    Sdk.SidecarThreadLineExited -> stringResource(R.string.bot_run_exited, line.text)
    Sdk.SidecarThreadLinePlanLimit -> stringResource(R.string.plan_limit_title, line.text)
    Sdk.SidecarThreadLineEnded -> stringResource(R.string.bot_run_ended)
    Sdk.SidecarThreadLineNotesNotStored ->
        stringResource(if (line.detail == Sdk.SidecarThreadNotesNotRead) R.string.bot_run_notes_not_read else R.string.bot_run_notes_unavailable)
    else -> null
}

/** The line above a thread for each removed device whose part nobody had checked. */
@Composable
internal fun threadNotCheckedWords(notChecked: List<BotThreadNotChecked>): List<String> =
    notChecked.map { stringResource(R.string.thread_not_checked, pageName(it.deviceName)) }

@Composable
private fun goneWords(gone: String): String = stringResource(
    when (gone) {
        Sdk.SidecarThreadGoneErased -> R.string.bot_run_gone_erased
        Sdk.SidecarThreadGoneExpired -> R.string.bot_run_gone_expired
        Sdk.SidecarThreadGoneAway -> R.string.bot_run_gone_away
        else -> R.string.bot_run_gone_invalid
    },
)

// the whole row is the button, and says which way it goes
@Composable
internal fun Modifier.expands(can: Boolean, open: Boolean, toggle: () -> Unit): Modifier {
    if (!can) return this
    val label = stringResource(if (open) R.string.bot_run_show_less else R.string.bot_run_show_more)
    return clickable(role = Role.Button, onClickLabel = label, onClick = toggle).heightIn(min = KitSpace.target)
}

/** The first or the last [count] lines of [text], or null where that is all of it. It copies no more than it shows. */
internal fun foldLines(text: String, count: Int, fromEnd: Boolean): String? {
    val whole = text.trimEnd()
    var at = if (fromEnd) whole.length else -1
    repeat(count) {
        at = if (fromEnd) whole.lastIndexOf('\n', at - 1) else whole.indexOf('\n', at + 1)
        if (at < 0) return null
    }
    return if (fromEnd) whole.substring(at + 1) else whole.substring(0, at)
}

private const val THINKING_LINES = 3
private const val PROPOSED_EVENTS = 3
private const val OUTPUT_LINES = 3

// a quicker call shows no time
private const val SHOWN_MILLIS = 1000L
