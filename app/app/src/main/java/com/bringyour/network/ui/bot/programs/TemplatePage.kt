package com.bringyour.network.ui.bot.programs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bringyour.network.R
import com.bringyour.network.ui.bot.balance.computeBalanceMoney
import com.bringyour.network.ui.components.tabletReadableColumn

/** The verified release supplies every card. An absent measurement never becomes a marketing claim. */
@Composable
internal fun TemplateScreen(
    page: TemplatePage,
    owner: TemplatePageModel,
    picker: @Composable (task: String, onBack: () -> Unit, onModelChosen: (String) -> Unit) -> Unit,
) {
    BackHandler(onBack = owner::close)
    LazyColumn(
        modifier = Modifier.fillMaxSize().tabletReadableColumn().testTag("program-templates"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TextButton(onClick = owner::close) { Text(stringResource(R.string.back)) }
            TemplateHeading(R.string.templates)
        }
        when (page) {
            TemplatePage.Busy -> item { CircularProgressIndicator() }
            TemplatePage.Failed -> item { Text(stringResource(R.string.templates_unavailable)) }
            is TemplatePage.Gallery -> {
                if (page.cards.isEmpty()) item { Text(stringResource(R.string.templates_unavailable)) }
                items(page.cards, key = { it.id }) { card ->
                    TemplateCardText(card)
                    TextButton(onClick = { owner.choose(card) }) { Text(stringResource(R.string.support_preview)) }
                    HorizontalDivider()
                }
            }
            is TemplatePage.Choice -> item { TemplateForm(page, owner) }
            is TemplatePage.DraftSettings -> item {
                val shown = page.upgrade
                TemplateHeading(R.string.templates_drafts)
                TemplateField(R.string.programs_repository, shown.repository)
                TemplateField(R.string.bot_agent_model, shown.priorDraftModel ?: stringResource(R.string.off))
                Text(stringResource(R.string.templates_draft_settings))
                var choosing by remember(page) { mutableStateOf(false) }
                if (shown.priorDraftModel != null) {
                    TextButton(onClick = { owner.drafts(page, null) }) { Text(stringResource(R.string.off)) }
                }
                TextButton(onClick = { choosing = true }) { Text(stringResource(R.string.bot_agent_model)) }
                if (choosing) {
                    val back = { choosing = false }
                    Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                        picker("research", back) { model ->
                            if (choosing) {
                                choosing = false
                                owner.drafts(page, model)
                            }
                        }
                    }
                }
            }
            is TemplatePage.Review -> {
                val plan = page.plan
                if (plan.draftChange) {
                    item { TemplateSettingsReview(page, owner, picker) }
                } else {
                    installDetails(page, owner, picker)
                }
            }
            is TemplatePage.Checks -> templateChecks(page, owner)
            is TemplatePage.Report -> templateReport(page.result)
            is TemplatePage.Result -> item {
                val receipt = page.receipt
                when {
                    receipt.pending != null -> Text(stringResource(R.string.team_people_pending))
                    receipt.parked -> Text(stringResource(R.string.templates_proposal))
                    else -> Text(stringResource(R.string.done))
                }
                receipt.branch?.let { TemplateField(R.string.templates_branch, it) }
                receipt.pending?.let { TemplateCode(it) }
                if (receipt.pending != null && receipt.draftChange) {
                    TextButton(onClick = { owner.retry(page) }) { Text(stringResource(R.string.retry)) }
                }
            }
        }
    }
}

/** These controls cannot open an install, change the reviewer or reset the run clock. */
@Composable
private fun TemplateSettingsReview(
    page: TemplatePage.Review,
    owner: TemplatePageModel,
    picker: @Composable (task: String, onBack: () -> Unit, onModelChosen: (String) -> Unit) -> Unit,
) {
    val plan = page.plan
    val locale = LocalConfiguration.current.locales[0]
    TemplateHeading(R.string.templates_drafts)
    Text(stringResource(R.string.templates_draft_settings))
    TemplateCode(plan.name + " · " + plan.version)
    TemplateCode(plan.sha256)
    TemplateField(R.string.programs_repository, plan.repository)
    TemplateField(R.string.templates_runner, plan.runner)
    TemplateField(R.string.programs_schedule, plan.trigger + " · " + plan.zone)
    TemplateField(R.string.bot_agent_model, plan.model)
    TemplateDrafts(page, owner, picker)
    TemplateReviewers(page, owner, picker)
    TemplateField(R.string.programs_run_budget, computeBalanceMoney(plan.runNanoUsd, locale))
    TemplateField(R.string.programs_month_budget, computeBalanceMoney(plan.monthNanoUsd, locale))
    TemplateCode(plan.digest)
    if (plan.canInstall) {
        Button(onClick = { owner.confirm(page) }, modifier = Modifier.testTag("confirm-draft-change")) {
            Text(stringResource(R.string.save))
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.installDetails(
    page: TemplatePage.Review,
    owner: TemplatePageModel,
    picker: @Composable (task: String, onBack: () -> Unit, onModelChosen: (String) -> Unit) -> Unit,
) {
    val plan = page.plan
    item {
        TemplateCardText(page.choice.card)
        TemplateField(R.string.programs_repository, plan.repository)
        TemplateCode(plan.base)
        TemplateField(R.string.app_language, plan.languages.orEmpty().joinToString())
        TemplateField(R.string.templates_unsupported, plan.unsupported.orEmpty().joinToString())
        TemplateField(R.string.templates_missing_pins, plan.missingPins.orEmpty().joinToString())
        TemplateHeading(R.string.templates_checks)
    }
    items(plan.checks.orEmpty()) { check ->
        Text(listOf(check.tool, check.version, check.language, check.licence).joinToString(" · "))
        TemplateCode(check.command.joinToString(" "))
        plan.pins?.get(check.tool + "@" + check.version)?.let { TemplateCode(it) }
    }
    items(plan.files.orEmpty()) { TemplateDiff(it) }
    items(plan.changes.orEmpty()) { TemplateDiff(it) }
    item {
        TemplateField(R.string.templates_baseline, plan.baseline)
        for ((name, hash) in plan.lockfiles.orEmpty()) {
            TemplateCode(name)
            TemplateCode(hash)
        }
        TemplateField(R.string.programs_goal, plan.instructions)
        TemplateField(R.string.templates_runner, plan.runner.ifBlank { stringResource(R.string.templates_unavailable) })
        TemplateField(R.string.programs_schedule, plan.trigger + " · " + plan.zone)
        TemplateField(R.string.bot_agent_model, listOf(plan.task, plan.model).joinToString(" · "))
        val locale = LocalConfiguration.current.locales[0]
        if (plan.template == "evals") TemplateDrafts(page, owner, picker)
        if (!plan.proposal) TemplateReviewers(page, owner, picker)
        TemplateField(R.string.programs_run_budget, computeBalanceMoney(plan.runNanoUsd, locale))
        TemplateField(R.string.programs_month_budget, computeBalanceMoney(plan.monthNanoUsd, locale))
        TemplateField(R.string.templates_branch, plan.prefix)
        Text(stringResource(R.string.programs_template))
        TemplateCode(plan.digest)
        if (plan.proposal) Text(stringResource(R.string.templates_proposal))
        if (!plan.proposal && !plan.canInstall) Text(stringResource(R.string.templates_unavailable))
        TextButton(onClick = { owner.edit(page) }) { Text(stringResource(R.string.programs_edit)) }
        if (plan.canInstall && !plan.proposal) {
            val label = if (page.choice.upgrade != null) R.string.update else R.string.templates_install
            Button(onClick = { owner.confirm(page) }, modifier = Modifier.testTag("confirm-template")) {
                Text(stringResource(label))
            }
        }
    }
}

/** T69 stages an independent choice. Only a new T51 preview may be approved. */
@Composable
private fun TemplateReviewers(
    page: TemplatePage.Review,
    owner: TemplatePageModel,
    picker: @Composable (task: String, onBack: () -> Unit, onModelChosen: (String) -> Unit) -> Unit,
) {
    val terms = page.plan.reviewers
    val locale = LocalConfiguration.current.locales[0]
    val host = owner.reviewer
    var selecting by remember(page) { mutableStateOf(false) }
    var selected by remember(page) { mutableStateOf<String?>(null) }
    val active = terms.values.map { it.key }.distinct().singleOrNull()
    val available = (terms.values.map { it.model } + listOfNotNull(selected, page.plan.model))
        .filter { it.isNotBlank() }.distinct()
    if (!page.plan.draftChange && host != null) {
        host.Reviewer(page.draftKey, active, available) { model, quote ->
            owner.changeReviewer(page, model, quote)
        }
        TextButton(onClick = { selecting = true }) { Text(stringResource(R.string.bot_agent_model)) }
    } else if (!page.plan.draftChange) {
        Text(stringResource(R.string.templates_unavailable))
    }
    for ((agent, card) in terms.toSortedMap()) {
        val mode = when (card.choice) {
            "none" -> stringResource(R.string.off)
            "auto" -> stringResource(R.string.auto)
            else -> card.model
        }
        TemplateCode(listOf(agent, mode, card.model, card.label).filter { it.isNotBlank() }.distinct().joinToString(" · "))
        if (card.choice != "none") {
            TemplateField(R.string.templates_review_hold, computeBalanceMoney(2L * card.worstCaseNanoUsd, locale))
        }
        if (card.sameFamily) Text(stringResource(R.string.templates_same_family))
        if (card.disclosureId.isNotEmpty()) {
            TemplateCode(card.disclosureId + " · " + card.disclosureVersion)
        }
    }
    if (selecting) {
        val back = { selecting = false }
        Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            picker(page.plan.task, back) { model ->
                if (selecting) {
                    selecting = false
                    selected = model
                }
            }
        }
    }
}

/** The selection-only picker never changes the worker. The new private quote comes from the host. */
@Composable
private fun TemplateDrafts(
    page: TemplatePage.Review,
    owner: TemplatePageModel,
    picker: @Composable (task: String, onBack: () -> Unit, onModelChosen: (String) -> Unit) -> Unit,
) {
    val quote = page.plan.drafts
    var choosing by remember(page) { mutableStateOf(false) }
    TemplateField(R.string.templates_drafts, quote?.model ?: stringResource(R.string.off))
    if (quote == null) {
        Text(stringResource(R.string.templates_draft_hint))
    } else {
        val locale = LocalConfiguration.current.locales[0]
        TemplateField(R.string.templates_draft_cost, computeBalanceMoney(quote.extraNanoUsd, locale))
        TemplateCode(quote.label)
        if (quote.disclosureId.isNotEmpty()) {
            TemplateCode(quote.disclosureId + " · " + quote.disclosureVersion)
        }
        TextButton(onClick = { owner.drafts(page, null) }) { Text(stringResource(R.string.off)) }
    }
    TextButton(onClick = { choosing = true }, modifier = Modifier.testTag("template-draft-picker")) {
        Text(stringResource(R.string.bot_agent_model))
    }
    if (choosing) {
        val back = { choosing = false }
        Dialog(
            onDismissRequest = back,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            picker("research", back) { model ->
                if (choosing) {
                    choosing = false
                    owner.drafts(page, model)
                }
            }
        }
    }
}

/** The connected repository resolves at the host. Inputs stay in memory and never enter navigation arguments. */
@Composable
private fun TemplateForm(choice: TemplatePage.Choice, owner: TemplatePageModel) {
    var repository by remember(choice) { mutableStateOf(choice.selection.repository) }
    var trigger by remember(choice) { mutableStateOf(choice.selection.trigger) }
    var zone by remember(choice) { mutableStateOf(choice.selection.zone) }
    TemplateCardText(choice.card)
    OutlinedTextField(
        value = repository,
        onValueChange = { repository = it },
        enabled = choice.upgrade == null,
        label = { Text(stringResource(R.string.programs_repository)) },
        singleLine = true,
    )
    OutlinedTextField(
        value = trigger,
        onValueChange = { trigger = it },
        label = { Text(stringResource(R.string.programs_schedule)) },
        placeholder = { Text(choice.card.trigger) },
        singleLine = true,
    )
    OutlinedTextField(
        value = zone,
        onValueChange = { zone = it },
        label = { Text(stringResource(R.string.settings_calendar_zone)) },
        singleLine = true,
    )
    Button(
        onClick = { owner.preview(choice, repository, trigger, zone) },
        enabled = repository.isNotBlank(),
    ) { Text(stringResource(R.string.support_preview)) }
}

@Composable
private fun TemplateCardText(card: TemplateCard) {
    Text(card.name + " · " + card.version, style = MaterialTheme.typography.titleMedium)
    Text(card.summary)
    TemplateField(R.string.app_language, card.languages.joinToString())
    TemplateField(R.string.programs_tools, card.installs.joinToString())
    TemplateField(R.string.programs_schedule, card.trigger)
    Text(stringResource(R.string.templates_signed))
    TemplateCode(card.sha256)
}

/** Keep repository text, including every line of the before and after versions, visually distinct. */
@Composable
internal fun TemplateDiff(change: TemplateChange) {
    val label = when (change.action) {
        "adopt" -> R.string.templates_kept
        "new" -> R.string.templates_new
        "merge" -> R.string.templates_merged
        "beside" -> R.string.templates_beside
        "baseline" -> R.string.templates_baseline
        else -> R.string.update
    }
    TemplateField(label, change.path)
    if (change.action != "new" && change.action != "adopt") {
        Text(stringResource(R.string.settings_calendar_before))
        TemplateCode(change.before)
        Text(stringResource(R.string.templates_after))
    }
    TemplateCode(change.after)
}

@Composable
internal fun TemplateHeading(label: Int) {
    Text(stringResource(label), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
}

@Composable
internal fun TemplateField(label: Int, value: String) {
    if (value.isBlank()) return
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
        Text(value)
    }
}

@Composable
internal fun TemplateCode(value: String) {
    Text(
        value,
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline).padding(8.dp),
        fontFamily = FontFamily.Monospace,
        style = MaterialTheme.typography.bodySmall,
    )
}
