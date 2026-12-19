package com.bringyour.network.ui.bot

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground

/** This count is independent of the live approval count and is never inferred from a failed read. */
@Composable
internal fun BotThreadBadge(review: BotThreadReview?) {
    val text = when {
        review == null -> stringResource(R.string.bot_thr_title) + " · —"
        review.total == 0 -> stringResource(R.string.bot_thr_zero)
        LocalConfiguration.current.screenWidthDp < 600 ->
            pluralStringResource(R.plurals.bot_thr_open, review.total, review.total)
        else -> listOfNotNull(
            pluralStringResource(R.plurals.bot_thr_questions, review.questions, review.questions),
            pluralStringResource(R.plurals.bot_thr_unmerged, review.work, review.work),
            if (review.problems > 0) pluralStringResource(R.plurals.bot_thr_problems, review.problems, review.problems) else null,
        ).joinToString(" · ")
    }
    Text(
        text = if (review?.digest != null) "• $text" else text,
        modifier = Modifier.testTag("thread-count"),
        style = MaterialTheme.typography.labelMedium,
        color = if (review?.amber == true) Amber else TextOnBackground,
    )
}

@Composable
internal fun BotThreadScreen(
    model: BotThreadModel,
    privacy: (() -> Unit)? = null,
    editor: ((String) -> Unit)? = null,
) {
    val ui = model.ui
    val review = ui.review
    BackHandler(onBack = model::back)
    Column(
        Modifier.fillMaxSize().background(PageBackground).tabletReadableColumn()
            .padding(horizontal = 16.dp).imePadding().testTag("thread-screen"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = model::back) { Text(stringResource(R.string.back)) }
            Text(
                stringResource(R.string.bot_thr_title),
                color = TextOnBackground,
                style = MaterialTheme.typography.titleLarge,
            )
        }
        if (ui.busy) {
            CircularProgressIndicator()
        } else if (ui.failed || review == null) {
            ThreadNote(stringResource(R.string.bot_thr_unavailable))
            TextButton(onClick = model::open) { Text(stringResource(R.string.retry)) }
        } else if (ui.preview != null && ui.choice != null) {
            key(ui.choice, ui.preview) { ThreadApproval(model, ui.choice, ui.preview) }
        } else if (ui.selected != null) {
            LazyColumn {
                item {
                    ThreadRow(ui.selected, detailed = true)
                    ThreadActions(ui.selected, model, privacy, editor)
                }
            }
        } else {
            ThreadGroups(model, review)
        }
    }
}

/** The medium phone list keeps current decisions visible. The largest tier also provides a
 * count strip and local search. A partial result has no batch or backlog action. */
@Composable
private fun ThreadGroups(model: BotThreadModel, review: BotThreadReview) {
    val compact = LocalConfiguration.current.screenWidthDp < 600
    var selected by remember(review.cursor) { mutableStateOf<Int?>(null) }
    var query by remember(review.cursor) { mutableStateOf("") }
    var expanded by remember(review.cursor) { mutableStateOf(emptySet<Int>()) }
    val listing = remember(review, compact, selected, query, expanded) {
        review.listing(compact, selected, query, expanded)
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("thread-groups")) {
        item {
            Column {
                BotThreadBadge(review)
                if (selected == null && query.isEmpty()) {
                    com.bringyour.network.ui.bot.providers.ProviderCards(needsYouOnly = true)
                }
                if (listing.large) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text(stringResource(R.string.bot_sessions_search_action)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("thread-search"),
                    )
                    LazyRow {
                        item {
                            FilterChip(
                                selected = selected == null,
                                onClick = { selected = null },
                                label = { Text(stringResource(R.string.models_mode_all)) },
                            )
                        }
                        itemsIndexed(review.groups) { index, group ->
                            FilterChip(
                                selected = selected == index,
                                onClick = { selected = if (selected == index) null else index },
                                label = { Text(botSanitize(group.name) + " · " + group.rows.size) },
                                modifier = Modifier.padding(start = 8.dp).testTag("thread-filter-$index"),
                            )
                        }
                    }
                }
                if (!listing.filtered && review.rows.any { it.kind == "work" && it.open && it.actionable }) {
                    ThreadAction(R.string.bot_thr_all) { model.preview(BotThreadChoice("finish", all = true)) }
                }
            }
        }
        listing.groups.forEach { section ->
            val group = section.group
            item {
                Column {
                    if (section.canFold) {
                        val state = stringResource(if (section.folded) R.string.collapsed else R.string.expanded)
                        TextButton(
                            onClick = {
                                expanded = if (section.folded) expanded + section.index else expanded - section.index
                            },
                            modifier = Modifier.testTag("thread-group-${section.index}").semantics { stateDescription = state },
                        ) {
                            Text(botSanitize(group.name) + " · " + group.rows.size + if (section.folded) " ▸" else " ▾")
                        }
                    } else {
                        ThreadHeading(group.name)
                    }
                    if (!section.folded && !listing.filtered) {
                        if (group.kind == "repository" && group.rows.any { it.kind == "work" && it.open && it.actionable }) {
                            val repository = group.rows.firstOrNull { it.repository.isNotBlank() }?.repository
                            if (repository != null) {
                                ThreadAction(R.string.bot_thr_all) {
                                    model.preview(BotThreadChoice("finish", all = true, repository = repository))
                                }
                            }
                        }
                        if (group.kind == "backlog") {
                            ThreadAction(R.string.bot_thr_drop) {
                                model.preview(BotThreadChoice("drop", backlog = group.backlog))
                            }
                        }
                    }
                }
            }
            if (!section.folded) {
                items(group.rows, key = { it.id }) { row ->
                    Column(Modifier.fillMaxWidth().clickable { model.select(row) }.testTag("thread-row-${row.id}")) {
                        ThreadRow(row)
                    }
                }
            }
        }
    }
}

@Composable
private fun ThreadAge(millis: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT) }
    val minutes = millis / 60_000
    return formatter.format(
        when {
            minutes >= 1_440 -> Measure(minutes / 1_440, MeasureUnit.DAY)
            minutes >= 60 -> Measure(minutes / 60, MeasureUnit.HOUR)
            else -> Measure(minutes, MeasureUnit.MINUTE)
        },
    )
}

@Composable
private fun ThreadRow(row: BotThreadRow, detailed: Boolean = false) {
    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (row.untrusted) ThreadNote(stringResource(R.string.bot_thr_untrusted))
        Text(
            botSanitize(row.title),
            color = if (row.amber && row.waitsOn == "person" && row.open) Amber else TextOnBackground,
            style = MaterialTheme.typography.titleMedium,
        )
        listOf(row.why, row.next, row.closed).filter(String::isNotBlank).forEach { ThreadNote(it) }
        ThreadNote(
            listOf(
                row.device, row.worktree, row.repository, row.branch, row.source,
            )
                .filter(String::isNotBlank).joinToString(" · "),
        )
        if (row.open && row.waitsOn == "person") {
            Text(ThreadAge(row.ageMillis), color = if (row.amber) Amber else TextMuted)
        }
        if (row.kind == "problem") {
            ThreadNote(stringResource(R.string.bot_thr_reports, row.problemRunIds.size))
            if (detailed) row.problemRunIds.forEach { ThreadNote(it) }
        }
        if (detailed) {
            row.paths.forEach { ThreadNote(it) }
            if (row.default.isNotBlank()) ThreadNote(row.default)
        }
    }
}

@Composable
private fun ThreadActions(row: BotThreadRow, model: BotThreadModel, privacy: (() -> Unit)?, editor: ((String) -> Unit)?) {
    when {
        row.unverified -> ThreadNote(stringResource(R.string.bot_thr_unavailable))
        row.what == "redacted" -> ThreadAction(R.string.bot_thr_privacy, enabled = privacy != null && row.open) { model.openOwned(row, privacy, null) }
        row.what == "editor draft" -> ThreadAction(R.string.bot_thr_editor, enabled = editor != null && row.open) { model.openOwned(row, null, editor) }
        !row.actionable -> ThreadNote(stringResource(R.string.bot_thr_unavailable))
        row.state == "dropped" && row.restoreUntilMillis > 0L ->
            ThreadAction(R.string.bot_thr_restore) { model.preview(BotThreadChoice("restore", row.id)) }
        row.open -> {
            val title = if (row.kind == "problem") R.string.bot_thr_fixed else R.string.bot_thr_finish
            if (row.what != "pull request") {
                ThreadAction(title) { model.preview(BotThreadChoice("finish", row.id)) }
            }
            if (row.kind == "question" && row.canRecommend) {
                ThreadAction(R.string.bot_thr_recommended) {
                    model.preview(BotThreadChoice("finish", row.id, recommended = true))
                }
            }
            if (row.question == null) {
                ThreadAction(R.string.bot_thr_drop) { model.preview(BotThreadChoice("drop", row.id)) }
            }
        }
    }
}

@Composable
private fun ThreadAction(title: Int, enabled: Boolean = true, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled) { Text(stringResource(title)) }
}

@Composable
private fun ThreadNote(text: String) {
    Text(botSanitize(text), style = MaterialTheme.typography.bodyMedium, color = TextMuted)
}

@Composable
private fun ThreadHeading(text: String) {
    Text(botSanitize(text), style = MaterialTheme.typography.titleMedium, color = TextOnBackground)
}

/** Render the exact decision and all members. There is no confirm while the SDK still needs input. */
@Composable
private fun ThreadApproval(model: BotThreadModel, choice: BotThreadChoice, preview: BotThreadPreview) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("thread-preview")) {
        item { ThreadSummary(preview) }
        item {
            when (preview.need) {
                "practice" -> {
                    if (choice.all && choice.repository == null) {
                        ThreadNote(stringResource(R.string.bot_thr_one_repository))
                    } else {
                        ThreadAction(R.string.bot_thr_merge) { model.preview(choice.copy(practice = "merge")) }
                        ThreadAction(R.string.bot_thr_pull) { model.preview(choice.copy(practice = "pull_request")) }
                    }
                }
                "answer" -> {
                    var text by remember { mutableStateOf("") }
                    ThreadReply(text) { text = it }
                    ThreadAction(R.string.bot_thr_review, enabled = text.isNotBlank()) {
                        model.preview(choice.copy(answer = text))
                    }
                }
                "answers" -> preview.question?.let { card ->
                    ThreadCardAnswers(card) { model.preview(choice.copy(answers = it)) }
                }
            }
            if (preview.canConfirm) {
                if (choice.verb == "drop" && choice.id != null && !choice.closePull && preview.closePullAvailable) {
                    ThreadAction(R.string.bot_thr_close_pull) { model.preview(choice.copy(closePull = true)) }
                }
                if (
                    choice.verb == "finish" && !choice.always && !preview.untrusted &&
                    preview.plan?.items?.distinct()?.size == 1
                ) {
                    ThreadAction(R.string.bot_thr_always) { model.preview(choice.copy(always = true)) }
                }
                val label = when (choice.verb) {
                    "restore" -> R.string.bot_thr_restore
                    "drop" -> R.string.bot_thr_drop
                    else -> if (model.ui.selected?.kind == "problem") R.string.bot_thr_fixed else R.string.bot_thr_finish
                }
                Button(onClick = { model.confirm(preview) }, modifier = Modifier.testTag("thread-confirm")) {
                    Text(stringResource(label))
                }
            }
        }
    }
}

@Composable
private fun ThreadSummary(preview: BotThreadPreview) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ThreadHeading(preview.title)
        if (preview.untrusted) ThreadNote(stringResource(R.string.bot_thr_untrusted))
        preview.lines.orEmpty().forEach { ThreadNote(it) }
        if (preview.blocked.isNotBlank()) ThreadNote(preview.blocked)
    }
}

@Composable
private fun ThreadReply(text: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = text,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().testTag("thread-reply"),
        label = { Text(stringResource(R.string.bot_thr_reply)) },
    )
}

@Composable
private fun ThreadCardAnswers(card: BotThreadCard, review: (List<BotThreadAnswer>) -> Unit) {
    var answers by remember(card) { mutableStateOf(mapOf<Int, BotThreadAnswer>()) }
    card.questions.forEachIndexed { index, question ->
        val answer = answers[index]
        val selected = answer?.choices.orEmpty()
        ThreadHeading(question.question)
        question.options.forEachIndexed { item, option ->
            TextButton(onClick = {
                val next = when {
                    item in selected -> selected - item
                    question.multi -> selected + item
                    else -> listOf(item)
                }
                answers = if (next.isEmpty()) answers - index else {
                    answers + (index to BotThreadAnswer(index, choices = next))
                }
            }) {
                Text((if (item in selected) "✓ " else "") + botSanitize(option.label))
            }
            ThreadNote(option.description)
            if (option.preview.isNotBlank()) ThreadNote(option.preview)
        }
        ThreadReply(answer?.other.orEmpty()) { text ->
            answers = if (text.isBlank()) answers - index else answers + (index to BotThreadAnswer(index, other = text))
        }
    }
    ThreadAction(
        R.string.bot_thr_review,
        enabled = answers.isNotEmpty() && answers.size == card.questions.size,
    ) { review(card.questions.indices.map { answers.getValue(it) }) }
}
