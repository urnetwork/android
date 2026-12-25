package com.bringyour.network.ui.bot

import com.bringyour.network.ui.bot.review.ApprovalFilesRows
import com.bringyour.network.ui.settings.privacy.RunSelectableText

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.bot.files.BotFileCard
import com.bringyour.network.ui.bot.files.BotFileDetails
import com.bringyour.network.ui.bot.files.botFileMentions
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground
import java.util.Locale

/*
 * T1's terminal entries: what each event folded into, drawn. Every string an
 * entry carries came from a model, a tool or a page: it shows as plain text,
 * and a search result's link opens only when the person taps it.
 */

/** One entry of the terminal. */
@Composable
internal fun BotTerminalEntryRow(
    entry: BotTerminalEntry,
    ui: BotRunUi,
    settings: BotRunSettings,
    actions: BotRunActions,
    openLink: (String) -> Unit,
    workLabels: BotWorkLabels,
) {
    when (entry) {
        is BotTerminalEntry.Prompt -> BotPromptRow(entry)
        is BotTerminalEntry.Assistant -> BotAnswerRow(entry, settings, actions, ui.sessionAgent.orEmpty())
        is BotTerminalEntry.Tool -> BotToolCard(entry, ui, settings, openLink)
        is BotTerminalEntry.Status -> BotStatusRow(entry)
        is BotTerminalEntry.Approval -> BotApprovalCard(entry, ui, actions)
        is BotTerminalEntry.Request -> BotRequestCard(entry, ui, actions)
        is BotTerminalEntry.Line -> BotLineRow(entry)
        is BotTerminalEntry.Review -> BotReviewCard(entry.check)
        is BotTerminalEntry.Plan -> BotPlanCardRow(
            entry = entry,
            labels = workLabels,
            opens = entry.card.target.pair == ui.planOpens,
            onOpen = actions::openPlan,
            tiers = settings.workTiers,
        )
    }
}

// No interactive text or interpretation of the reviewer's fields. Only
// the separately issued, pending select request can answer the core.
@Composable
private fun BotReviewCard(check: BotEvent.Review) {
    val title = if (check.pass) R.string.delivery_review_passed else R.string.delivery_review_failed
    val severity = when (check.severity) {
        "minor" -> R.string.delivery_review_minor
        "major" -> R.string.delivery_review_major
        "blocker" -> R.string.delivery_review_blocker
        else -> null
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
            .border(1.dp, MainBorderBase, RoundedCornerShape(10.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = if (check.pass) Green else Red)
        Text(check.model, style = MaterialTheme.typography.bodyMedium, color = TextOnBackground)
        if (severity != null) Text(stringResource(severity), style = MaterialTheme.typography.labelMedium, color = TextMuted)
        if (check.reasons.isNotEmpty()) {
            Text(stringResource(R.string.delivery_review_reading), style = MaterialTheme.typography.labelMedium, color = TextMuted)
            check.reasons.forEach { reason ->
                Text(reason.criterion, style = MaterialTheme.typography.titleSmall, color = TextOnBackground)
                Text(reason.finding, style = MaterialTheme.typography.bodyMedium, color = TextOnBackground)
                Text(reason.evidence, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
        }
        Text(
            stringResource(R.string.delivery_review_check) + " · " + botUsd(check.costNanoUsd),
            style = MaterialTheme.typography.labelMedium,
            color = TextMuted,
        )
    }
}

@Composable
private fun BotPromptRow(entry: BotTerminalEntry.Prompt) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text("›", style = MaterialTheme.typography.bodyMedium, color = BlueMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        RunSelectableText(
            entry.text, TextOnBackground,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
        )
    }
}

@Composable
private fun BotAnswerRow(
    entry: BotTerminalEntry.Assistant,
    settings: BotRunSettings,
    actions: BotRunActions,
    agent: String,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        if (entry.thinking.isNotEmpty()) {
            var shown by rememberSaveable(entry.key) { mutableStateOf(false) }
            val lines = entry.thinking.trimEnd().lines()
            val folded = settings.thinkingShownLineCount < lines.size
            Text(
                stringResource(id = R.string.bot_run_thinking),
                style = MaterialTheme.typography.labelSmall,
                color = TextFaint,
            )
            Text(
                if (shown || !folded) entry.thinking.trimEnd() else lines.takeLast(settings.thinkingShownLineCount).joinToString("\n"),
                style = MaterialTheme.typography.bodySmall,
                color = TextFaint,
            )
            if (folded) {
                BotShowMore(shown) { shown = !shown }
            }
        }
        if (entry.text.isNotEmpty()) {
            RunSelectableText(entry.text, TextOnBackground)
            if (!entry.writing) {
                val mentions = remember(entry.text, settings.searchResultMaxCount) {
                    botFileMentions(entry.text, settings.searchResultMaxCount)
                }
                val source = actions.fileCards
                if (source != null) mentions.forEach { path ->
                    key(source, agent, path) {
                        val open = {
                            if (source === actions.fileCards && source.current()) actions.file(path, agent)
                        }
                        val standalone = remember(entry.text, path) {
                            entry.text.lineSequence().any { it.trim().removeSurrounding("`") == path }
                        }
                        if (standalone) {
                            val card by produceState<BotFileCard?>(null, source, agent, path) {
                                value = source.preview(path, agent)
                            }
                            card?.let { current ->
                                Card(onClick = open, modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(12.dp)) { BotFileDetails(current) }
                                }
                            }
                        } else {
                            AssistChip(onClick = open, label = { Text(path) })
                        }
                    }
                }
            }
        }
        if (entry.writing) {
            CircularProgressIndicator(modifier = Modifier.padding(top = 4.dp).size(12.dp), strokeWidth = 1.5.dp, color = TextMuted)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BotToolCard(entry: BotTerminalEntry.Tool, ui: BotRunUi, settings: BotRunSettings, openLink: (String) -> Unit) {
    var expanded by rememberSaveable(entry.key) { mutableStateOf(false) }
    // the search line from the signed policy, by the id the call named: never the event's words
    val searchDisclosure = entry.search?.let { search ->
        ui.disclosures[search.disclosureId]?.takeIf { search.disclosureId.isNotEmpty() && it.summary.isNotEmpty() }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MainTintedBackgroundBase)
            .border(1.dp, MainBorderBase, RoundedCornerShape(10.dp))
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                entry.toolName,
                style = MaterialTheme.typography.labelMedium,
                color = BlueMedium,
                fontFamily = FontFamily.Monospace,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                entry.summary,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = TextOnBackground,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(8.dp))
            BotToolState(entry)
        }
        if (0 < entry.diff.added + entry.diff.removed) {
            Text(
                "+${entry.diff.added} −${entry.diff.removed}",
                modifier = Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                fontFamily = FontFamily.Monospace,
            )
        }
        if (entry.search != null && searchDisclosure != null) {
            BotSearchBody(entry.search, searchDisclosure, settings, openLink)
        } else if (entry.diff.lines.isNotEmpty()) {
            val folded = settings.toolCollapsedLineCount < entry.diff.lines.size
            val shown = if (expanded || !folded) entry.diff.lines else entry.diff.lines.take(settings.toolCollapsedLineCount)
            Column(modifier = Modifier.padding(top = 6.dp)) {
                shown.forEach { line ->
                    Text(
                        line.text,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = when (line.kind) {
                            BotDiffKind.ADDED -> Green
                            BotDiffKind.REMOVED -> Red
                            BotDiffKind.OTHER -> TextMuted
                        },
                    )
                }
                if (expanded && 0 < entry.diff.omitted) {
                    Text("…", style = MaterialTheme.typography.bodySmall, color = TextFaint)
                }
            }
            if (folded) {
                BotShowMore(expanded) { expanded = !expanded }
            }
        } else if (entry.output.lines.isNotEmpty()) {
            val folded = settings.toolCollapsedLineCount < entry.output.lines.size
            // the last lines show, where a command's result is
            val shown = if (expanded || !folded) entry.output.lines else entry.output.lines.takeLast(settings.toolCollapsedLineCount)
            Column(modifier = Modifier.padding(top = 6.dp)) {
                if ((expanded && 0 < entry.output.omitted) || (!expanded && folded)) {
                    Text("…", style = MaterialTheme.typography.bodySmall, color = TextFaint)
                }
                shown.forEach { line ->
                    RunSelectableText(
                        line, TextMuted,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                }
            }
            if (folded) {
                BotShowMore(expanded) { expanded = !expanded }
            }
        }
    }
}

@Composable
private fun BotToolState(entry: BotTerminalEntry.Tool) {
    when (entry.state) {
        BotToolState.RUNNING -> {
            val running = stringResource(id = R.string.bot_run_tool_running)
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp).semantics { stateDescription = running },
                strokeWidth = 1.5.dp,
                color = TextMuted,
            )
        }
        BotToolState.DONE, BotToolState.FAILED -> Row(verticalAlignment = Alignment.CenterVertically) {
            val failed = entry.state == BotToolState.FAILED
            Icon(
                if (failed) Icons.Filled.Close else Icons.Filled.Check,
                contentDescription = if (failed) stringResource(id = R.string.bot_run_tool_failed) else null,
                tint = if (failed) Red else Green,
                modifier = Modifier.size(14.dp),
            )
            if (0 <= entry.durationMs) {
                Spacer(Modifier.width(4.dp))
                Text(
                    stringResource(id = R.string.bot_run_duration, String.format(Locale.getDefault(), "%.1f", entry.durationMs / 1000.0)),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
            }
        }
    }
}

@Composable
private fun BotSearchBody(search: BotWebSearch, disclosure: BotDisclosure, settings: BotRunSettings, openLink: (String) -> Unit) {
    Column(modifier = Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (search.objective.isNotEmpty()) {
            Text(search.objective, style = MaterialTheme.typography.bodySmall, color = TextOnBackground)
        }
        search.results.take(settings.searchResultMaxCount).forEach { result ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, enabled = result.url.isNotEmpty()) { openLink(result.url) }
                    .heightIn(min = 48.dp),
            ) {
                Text(result.title.ifEmpty { result.url }, style = MaterialTheme.typography.bodySmall, color = BlueMedium, maxLines = 2)
                Text(result.site, style = MaterialTheme.typography.labelSmall, color = TextFaint, maxLines = 1)
            }
        }
        // T12's summary line, from the signed policy, and the search's price
        Text(
            disclosure.summary + (if (0 < search.priceNanoUsd) " · " + botUsd(search.priceNanoUsd) else ""),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
        )
    }
}

@Composable
private fun BotShowMore(expanded: Boolean, toggle: () -> Unit) {
    TextButton(onClick = toggle) {
        Text(
            stringResource(id = if (expanded) R.string.bot_run_show_less else R.string.bot_run_show_more),
            style = MaterialTheme.typography.labelMedium,
            color = TextMuted,
        )
    }
}

/** After each answer: model · badge · this answer's charge · the run's cost. */
@Composable
private fun BotStatusRow(entry: BotTerminalEntry.Status) {
    val parts = buildList {
        if (entry.model.isNotEmpty()) {
            add(entry.model)
        }
        botBadgeId(botAssurance(entry.label))?.let { add(stringResource(id = it)) }
        if (0 < entry.chargeNanoUsd) {
            add(stringResource(id = R.string.bot_run_cost_answer, botUsd(entry.chargeNanoUsd)))
        }
        if (0 < entry.runNanoUsd) {
            add(stringResource(id = R.string.bot_run_cost_run, botUsd(entry.runNanoUsd)))
        }
        entry.meter?.let { addAll(com.bringyour.network.ui.bot.amplifiers.meterWords(it)) }
    }
    if (parts.isNotEmpty()) {
        Text(
            parts.joinToString(" · "),
            modifier = Modifier.padding(vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = TextFaint,
        )
    }
}

/** The badge's words for a label: null for none known. */
internal fun botBadgeId(assurance: BotAssurance): Int? = when (assurance) {
    BotAssurance.LOCAL -> R.string.bot_run_badge_local
    BotAssurance.TEE -> R.string.bot_run_badge_tee
    BotAssurance.PROVIDER -> R.string.bot_run_badge_provider
    BotAssurance.NONE -> R.string.bot_run_badge_none
    BotAssurance.UNKNOWN -> null
}

/** What stands in place of the decisions of a request the person answered here, until the answer goes out. */
@Composable
internal fun BotApprovalUnsent() {
    Text(
        stringResource(id = R.string.bot_run_approval_unsent),
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun BotApprovalCard(entry: BotTerminalEntry.Approval, ui: BotRunUi, actions: BotRunActions) {
    val item = ui.decidable[entry.approvalId]
    val review = item?.review
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MainTintedBackgroundBase)
            .border(1.dp, if (entry.state.isEmpty()) Amber else MainBorderBase, RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            stringResource(id = if (review != null) R.string.delivery_review_failed else R.string.bot_run_approval_title),
            style = MaterialTheme.typography.titleSmall,
            color = if (entry.state.isEmpty()) Amber else TextMuted,
        )
        // the text this device's decision signs, where it may decide; the run's otherwise
        Text(
            item?.text?.ifEmpty { null } ?: entry.text,
            style = MaterialTheme.typography.bodySmall,
            color = TextOnBackground,
            fontFamily = FontFamily.Monospace,
        )
        if (entry.state.isEmpty() && item?.answerUnsent == false) item.files?.let { ApprovalFilesRows(it) }
        when {
            entry.state.isEmpty() && item?.answerUnsent == true -> BotApprovalUnsent()
            entry.state.isEmpty() && item != null && review != null -> {
                val deciding = entry.approvalId in ui.deciding
                if (BotRunScreenModel.DECISION_APPROVE in item.decisions) {
                    OutlinedButton(enabled = !deciding, onClick = { actions.decideDelivery(entry.approvalId, review, true) }) {
                        Text(stringResource(R.string.delivery_review_send_anyway))
                    }
                }
                if (BotRunScreenModel.DECISION_DENY in item.decisions) {
                    TextButton(enabled = !deciding, onClick = { actions.decideDelivery(entry.approvalId, review, false) }) {
                        Text(stringResource(R.string.delivery_review_dont_send), color = TextMuted)
                    }
                }
            }
            entry.state.isEmpty() && item != null -> {
                val deciding = entry.approvalId in ui.deciding
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (BotRunScreenModel.DECISION_APPROVE in item.decisions) {
                        val shown = item.files?.allShown != false
                        OutlinedButton(enabled = !deciding && shown, onClick = { actions.decide(entry.approvalId, approve = true) }) {
                            Text(stringResource(id = R.string.bot_run_approve))
                        }
                    }
                    if (BotRunScreenModel.DECISION_DENY in item.decisions) {
                        TextButton(enabled = !deciding, onClick = { actions.decide(entry.approvalId, approve = false) }) {
                            Text(stringResource(id = R.string.bot_run_deny), color = TextMuted)
                        }
                    }
                }
            }
            entry.state.isEmpty() -> Text(
                stringResource(id = R.string.bot_run_approval_elsewhere),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
            else -> Text(
                stringResource(
                    id = when {
                        entry.automatic -> R.string.bot_run_approved_auto
                        entry.state == BotTerminal.STATE_APPROVED -> R.string.bot_run_approved
                        entry.state == STATE_DENIED -> R.string.bot_run_denied
                        else -> R.string.bot_run_approval_closed
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
    }
}

// approval_resolved's state for a person's refusal
private const val STATE_DENIED = "denied"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BotRequestCard(entry: BotTerminalEntry.Request, ui: BotRunUi, actions: BotRunActions) {
    val request = entry.request
    val answering = request.id in ui.answering
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MainTintedBackgroundBase)
            .border(1.dp, if (entry.open) BlueMedium else MainBorderBase, RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            request.title.ifEmpty { stringResource(id = R.string.bot_run_request_title) },
            style = MaterialTheme.typography.titleSmall,
            color = TextOnBackground,
        )
        if (request.message.isNotEmpty()) {
            Text(request.message, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        if (!entry.open) {
            Text(stringResource(id = R.string.bot_run_request_answered), style = MaterialTheme.typography.labelSmall, color = TextFaint)
            return@Column
        }
        when (request.method) {
            BotUiRequest.SELECT -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                request.options.forEach { option ->
                    OutlinedButton(enabled = !answering, onClick = { actions.answer(request.id, BotUiAnswer(value = option)) }) {
                        val review = request.id.startsWith("delivery_review/") &&
                            (request.options == listOf("Stop", "Send anyway") ||
                                request.options == listOf("Stop", "Send anyway", "Retry"))
                        val label = if (!review) null else when (option) {
                            "Stop" -> R.string.bot_run_stop
                            "Send anyway" -> R.string.delivery_review_send_anyway
                            "Retry" -> R.string.retry
                            else -> null
                        }
                        Text(if (label == null) option else stringResource(label))
                    }
                }
                TextButton(enabled = !answering, onClick = { actions.answer(request.id, BotUiAnswer(cancelled = true)) }) {
                    Text(stringResource(id = R.string.cancel), color = TextMuted)
                }
            }
            BotUiRequest.CONFIRM -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = !answering, onClick = { actions.answer(request.id, BotUiAnswer(confirmed = true)) }) {
                    Text(stringResource(id = R.string.yes))
                }
                TextButton(enabled = !answering, onClick = { actions.answer(request.id, BotUiAnswer(confirmed = false)) }) {
                    Text(stringResource(id = R.string.no), color = TextMuted)
                }
            }
            BotUiRequest.INPUT -> BotRequestInput(request, answering, actions)
            BotUiRequest.DISCLOSURE -> {
                val disclosure = ui.disclosures[request.disclosureId]?.takeIf { it.version == request.disclosureVersion }
                Text(
                    stringResource(id = if (disclosure == null) R.string.bot_run_notice_unread else R.string.bot_run_notice_asks),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (disclosure != null) {
                        OutlinedButton(enabled = !answering, onClick = { actions.openDisclosure(request.id) }) {
                            Text(stringResource(id = R.string.bot_run_read_notice))
                        }
                    }
                    TextButton(enabled = !answering, onClick = { actions.answer(request.id, BotUiAnswer(cancelled = true)) }) {
                        Text(stringResource(id = R.string.bot_run_not_now), color = TextMuted)
                    }
                }
            }
            // a connect, and any method this build does not have: answered elsewhere, or cancelled
            else -> {
                Text(stringResource(id = R.string.bot_run_request_elsewhere), style = MaterialTheme.typography.bodySmall, color = TextMuted)
                TextButton(enabled = !answering, onClick = { actions.answer(request.id, BotUiAnswer(cancelled = true)) }) {
                    Text(stringResource(id = R.string.cancel), color = TextMuted)
                }
            }
        }
    }
}

@Composable
private fun BotRequestInput(request: BotUiRequest, answering: Boolean, actions: BotRunActions) {
    var value by rememberSaveable(request.id) { mutableStateOf("") }
    BotTextField(
        value = value,
        onValueChange = { value = it },
        placeholder = request.placeholder,
        enabled = !answering,
        singleLine = true,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(enabled = !answering, onClick = { actions.answer(request.id, BotUiAnswer(value = value)) }) {
            Text(stringResource(id = R.string.send))
        }
        TextButton(enabled = !answering, onClick = { actions.answer(request.id, BotUiAnswer(cancelled = true)) }) {
            Text(stringResource(id = R.string.cancel), color = TextMuted)
        }
    }
}

@Composable
internal fun BotLineRow(entry: BotTerminalEntry.Line) {
    val text = when (entry.kind) {
        BotLineKind.COMPACTING -> stringResource(id = R.string.bot_run_compacting)
        BotLineKind.COMPACTED -> stringResource(id = R.string.bot_run_compacted, entry.first, entry.second)
        BotLineKind.COMPACT_FAILED -> stringResource(id = R.string.bot_run_compact_failed) + "\n" + entry.text
        BotLineKind.PROBLEM -> stringResource(id = R.string.bot_run_problem_reported) + "\n" + entry.text
        BotLineKind.UNTRUSTED_PROBLEM -> stringResource(id = R.string.bot_run_problem_reported) + " · " +
            stringResource(id = R.string.bot_run_untrusted_text) + "\n" + entry.text
        BotLineKind.WAITED -> stringResource(R.string.bot_wait_waited, botWaitDuration(entry.first), entry.text)
        BotLineKind.PLAN_CUT -> stringResource(
            R.string.bot_work_parts, stringResource(R.string.bot_deadline_cut, entry.text), entry.detail,
        )
        BotLineKind.ABORTED -> stringResource(id = R.string.bot_run_stopped)
        BotLineKind.PICK_WARNING -> entry.text
        BotLineKind.FAILED -> stringResource(id = R.string.bot_run_run_failed) + "\n" + entry.text
        BotLineKind.RETRYING -> stringResource(id = R.string.bot_run_retrying, entry.first, entry.second)
        BotLineKind.SPAWNED -> stringResource(id = R.string.bot_run_spawned, entry.text)
        BotLineKind.EXITED -> stringResource(id = R.string.bot_run_exited, entry.text)
        BotLineKind.ENDED -> stringResource(id = R.string.bot_run_ended)
    }
    val failed = entry.kind == BotLineKind.FAILED || entry.kind == BotLineKind.COMPACT_FAILED
    Text(
        text,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        color = if (failed) Red else TextMuted,
    )
}
