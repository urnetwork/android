package com.bringyour.network.ui.bot.models

import com.bringyour.network.ui.bot.amplifiers.pair
import com.bringyour.network.ui.bot.amplifiers.testsFor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.bot.attached.HarnessOffer
import com.bringyour.network.ui.bot.botSanitize
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground
import kotlinx.coroutines.delay

@Composable
internal fun ModelTask.title() = stringResource(
    id = when (this) {
        ModelTask.CHAT -> R.string.picker_chat
        ModelTask.QUICK_FIX -> R.string.picker_quick_fix
        ModelTask.HARD_BUG -> R.string.picker_hard_bug
        ModelTask.BUILD -> R.string.picker_build
        ModelTask.FILES -> R.string.picker_files
        ModelTask.OPS -> R.string.picker_ops
        ModelTask.RESEARCH -> R.string.picker_research
    },
)

@Composable
private fun ModelTask.example() = stringResource(
    id = when (this) {
        ModelTask.CHAT -> R.string.picker_chat_example
        ModelTask.QUICK_FIX -> R.string.picker_quick_fix_example
        ModelTask.HARD_BUG -> R.string.picker_hard_bug_example
        ModelTask.BUILD -> R.string.picker_build_example
        ModelTask.FILES -> R.string.picker_files_example
        ModelTask.OPS -> R.string.picker_ops_example
        ModelTask.RESEARCH -> R.string.picker_research_example
    },
)

@Composable
private fun PickerHeading(text: String) {
    Text(text, modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

/** T4 keeps the type on this screen. A pick affects future runs only. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ModelPickerContent(
    model: ModelPickerModel,
    catalog: ModelsCatalog,
    plans: (() -> Unit)? = null,
    settings: ModelsSettings? = null,
    onAttachedTask: ((String) -> Unit)? = null,
    openGoogle: (() -> Unit)? = null,
) {
    val ui = model.ui
    val history = rememberModelTaskHistory()
    if (ui.failed) {
        Text(stringResource(id = R.string.models_change_failed), color = Amber)
        TextButton(onClick = model::refresh) { Text(stringResource(id = R.string.try_again)) }
    }
    val listing = ui.listing ?: return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ModelTask.entries.forEach { task ->
            FilterChip(
                selected = ui.task == task,
                enabled = !ui.saving,
                onClick = { model.task(task, history::save) },
                label = { Text(task.title()) },
            )
        }
    }
    PickerHeading(stringResource(id = R.string.picker_recommended, ui.task.title()))
    if (listing.baseline.isNotEmpty()) Text(botSanitize(listing.baseline), style = MaterialTheme.typography.bodySmall)
    listing.recommendations.forEach { id ->
        listing.row(id)?.let { row -> PickerChoice(model, row, catalog, true) }
    }
    val rows = listing.visible(ui.all)
    rows.filterNot { it.session }.groupBy { it.group }.forEach { (group, rows) ->
        PickerHeading(botSanitize(group))
        rows.forEach { row -> PickerChoice(model, row, catalog, false) }
    }
    if (ui.personal && settings != null) {
        AttachedPickerRows(model, rows.filter { it.session }, settings, onAttachedTask)
    }
    if (ui.personal && ui.all && openGoogle != null && !ui.failed) {
        val generation = model.generation
        PickerHeading(stringResource(R.string.google_plan_title))
        TextButton(onClick = { model.googlePlans(listing, generation, openGoogle) }, enabled = !ui.saving) {
            Text(stringResource(R.string.plans_connect))
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = ui.all, onClick = model::all, label = { Text(stringResource(id = R.string.bot_agents_show_all)) })
        TextButton(onClick = { model.explain(true) }) { Text(stringResource(id = R.string.picker_method)) }
        if (ui.personal) {
            TextButton(onClick = { model.settings(true) }) { Text(stringResource(id = R.string.settings)) }
        }
    }
    when {
        ui.confirm != null -> listing.row(ui.confirm)?.let { row ->
            PickerDialog(
                botSanitize(row.name),
                model::cancel,
                onSave = { model.pick(row) },
                saveLabel = if (ui.selectionOnly) stringResource(id = R.string.done) else null,
            ) {
                PickerDisclosure(row)
            }
        }
        ui.reset -> PickerDialog(stringResource(id = R.string.picker_reset), model::cancel, onSave = model::reset) {
            ui.lists.forEach { (task, view) ->
                PickerHeading(task.title())
                view.best?.let { row ->
                    Text(botSanitize(row.name))
                    PickerDisclosure(row)
                } ?: Text("—")
            }
        }
        ui.explanation -> PickerDialog(stringResource(id = R.string.picker_method), { model.explain(false) }) {
            Text(stringResource(id = R.string.picker_explanation))
            ModelTask.entries.forEach {
                PickerHeading(it.title())
                Text(it.example())
            }
            val links = LocalUriHandler.current
            ui.lists.values.flatMap { it.rows }.map { it.tag }.filter { it.source.isNotEmpty() }
                .distinctBy { it.source to it.priceDate }.forEach { tag ->
                    val label = botSanitize(listOf(tag.priceDate, tag.source).joinToString(" · "))
                    if (tag.source.startsWith("https://ur.io/")) {
                        TextButton(onClick = { links.openUri(tag.source) }) { Text(label) }
                    } else {
                        Text(label)
                    }
                }
        }
        ui.settings -> PickerDialog(stringResource(id = R.string.models_title), { model.settings(false) }) {
            ui.lists.forEach { (task, view) ->
                val fallback = if (catalog.recommended.isEmpty()) "—" else "${botSanitize(catalog.recommended)} · ${stringResource(id = R.string.picker_free)}"
                PickerHeading(task.title())
                Text(view.row(view.pick)?.let { botSanitize(it.name) } ?: fallback)
                TextButton(onClick = { model.task(task, history::save) }) { Text(stringResource(id = R.string.change)) }
            }
            if (plans != null) {
                TextButton(onClick = plans) { Text(stringResource(id = R.string.account_plans)) }
            }
            TextButton(onClick = model::reset, enabled = !ui.saving) { Text(stringResource(id = R.string.picker_reset)) }
        }
        ui.comparison != null -> listing.row(ui.comparison)?.let { row ->
            PickerDialog(
                botSanitize(row.name),
                { model.compare(null) },
                saveLabel = if (ui.selectionOnly) stringResource(id = R.string.done) else stringResource(id = R.string.picker_use_for, ui.task.title()),
                onSave = if (row.enabled && !ui.saving) ({ model.pick(row) }) else null,
            ) {
                PickerDisclosure(row)
                Text(stringResource(id = R.string.picker_harness_note))
                ui.lists.forEach { (task, view) ->
                    PickerHeading(task.title())
                    view.row(row.id)?.let { Text(it.badge()) } ?: Text("—")
                    view.rows.firstOrNull { it.own }?.let { own ->
                        Text("${stringResource(id = R.string.picker_free)} · ${botSanitize(own.name)} · ${own.badge()}", color = BlueMedium)
                    }
                }
                val tag = row.tag
                if (tag.source.isNotEmpty()) {
                    PickerHeading(ui.task.title())
                    PickerMetricsLine(row.name, tag.combination)
                    PickerMetricsLine(listing.baseline, tag.baseline)
                    if (tag.measured.isNotEmpty()) Text(stringResource(id = R.string.picker_rounds, botSanitize(tag.measured)))
                    Text(botSanitize(tag.source))
                }
                TextButton(onClick = { model.explain(true) }) { Text(stringResource(id = R.string.picker_method)) }
            }
        }
    }
}

@Composable
private fun PickerMetricsLine(name: String, data: PickerMetrics) {
    val locale = LocalConfiguration.current.locales[0]
    val price = modelsPrice(data.nanoUsdPerPass.toLong(), locale)
    val success = String.format(locale, "%.0f%%", data.success * 100)
    val time = String.format(locale, "%.2f", data.minutesPerPass)
    Text(botSanitize(name))
    Text(stringResource(id = R.string.picker_parts, price, success, time))
}

@Composable
private fun PickerDisclosure(row: PickerRow) {
    Text(botSanitize("${row.price} · ${row.privacy}"))
    listOfNotNull(row.worker, row.mentor).forEach { member ->
        val strength = when (member.harness) {
            "strong" -> stringResource(id = R.string.picker_strong)
            "weak" -> stringResource(id = R.string.picker_weak)
            else -> ""
        }
        Text(botSanitize("${member.name} · ${member.label}"))
        if (strength.isNotEmpty()) {
            val source = if (member.measured) member.measuredOn else stringResource(id = R.string.bot_harness_unmeasured)
            Text(botSanitize("$strength · $source"))
        }
        if (member.disclosure.isNotBlank()) Text(botSanitize(member.disclosure))
    }
}

/** Both the host's listing and the current settings must permit the task. Refresh the age while the picker is visible. */
@Composable
private fun AttachedPickerRows(
    model: ModelPickerModel,
    rows: List<PickerRow>,
    settings: ModelsSettings,
    onAttachedTask: ((String) -> Unit)?,
) {
    if (rows.isEmpty()) return
    val now = remember(rows) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(rows) {
        while (true) {
            delay(1_000L)
            now.longValue = System.currentTimeMillis()
        }
    }
    val shown = rows.filter { row ->
        row.worker?.attached?.visible(now.longValue) == true && (model.ui.all || row.taskAllowed(settings))
    }
    if (shown.isEmpty()) return
    PickerHeading(stringResource(R.string.attached_title))
    for (row in shown) {
        val worker = row.worker ?: continue
        val offer = worker.attached ?: continue
        val active = onAttachedTask != null && !model.ui.saving && row.taskAllowed(settings) && row.taskOffer(now.longValue) != null
        val statusResId = when {
            settings.readRule == ModelsReadRule.TEAM || worker.refusedBy == "floor" -> R.string.models_team_tee_floor
            settings.teeOnly || worker.refusedBy == "tee_only" -> R.string.models_tee_only_active
            worker.refusedBy == "provider" -> R.string.models_team_unsupported_harness
            !row.taskAllowed(settings) -> R.string.models_not_allowed
            offer.closed || now.longValue - offer.updated >= HarnessOffer.OFFER_LIFETIME -> R.string.bot_agent_status_offline
            !active -> R.string.sidecar_state_unavailable
            offer.busy -> R.string.attached_busy
            else -> R.string.bot_agent_status_idle
        }
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = PageBackground,
            modifier = Modifier.fillMaxWidth().focusRing(shape = MaterialTheme.shapes.medium)
                .clickable(enabled = active, role = Role.Button) {
                    if (onAttachedTask != null) model.openTask(row, settings, System.currentTimeMillis(), onAttachedTask)
                },
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(botSanitize(row.name), color = if (active) TextOnBackground else TextMuted, style = MaterialTheme.typography.titleSmall)
                Text(stringResource(id = R.string.models_unsigned), color = Amber)
                Text(stringResource(R.string.models_section_plan, botSanitize(offer.harness)))
                Text(botSanitize("${offer.effort} · ${offer.path}"), color = TextMuted)
                val statusText = if (statusResId == R.string.models_team_unsupported_harness) {
                    stringResource(id = statusResId, botSanitize(offer.harness))
                } else {
                    stringResource(id = statusResId)
                }
                Text(statusText, color = if (active) BlueMedium else TextMuted)
            }
        }
    }
}

@Composable
private fun PickerRow.badge() = botSanitize(badgeText(stringResource(id = R.string.picker_projected)))

@Composable
private fun PickerChoice(model: ModelPickerModel, row: PickerRow, catalog: ModelsCatalog, recommended: Boolean) {
    val ui = model.ui
    val chosen = row.id == ui.listing?.pick
    val locale = LocalConfiguration.current.locales[0]
    val active = row.enabled && !ui.saving
    val name = botSanitize(row.name)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (chosen || recommended) MainTintedBackgroundBase else PageBackground,
        modifier = Modifier.fillMaxWidth().focusRing(shape = MaterialTheme.shapes.medium)
            .semantics { selected = chosen }.clickable(enabled = active, role = Role.Button) { model.pick(row) },
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (chosen) "✓ $name" else name, color = if (active) TextOnBackground else TextMuted, style = MaterialTheme.typography.titleSmall)
            if (!row.signed) Text(stringResource(id = R.string.models_unsigned), color = Amber)
            val price = if (row.free) stringResource(id = R.string.picker_free) else botSanitize(row.price)
            Text("$price · ${botSanitize(row.privacy)}", color = if (row.local) BlueMedium else TextMuted)
            if (recommended) Text(botSanitize(row.why))
            if (chosen && !ui.selectionOnly) {
                val listing = ui.listing
                if (listing != null) {
                    val combination = row.pair(listing)
                    if (combination != null) {
                        PickerHeading(stringResource(R.string.amp_add))
                        row.suggestion?.let { Text(botSanitize(it.reason)) }
                        TextButton(onClick = { model.pick(combination) }, enabled = !ui.saving) {
                            Text(botSanitize(combination.name) + " · " + combination.badge())
                        }
                        row.testsFor(combination)?.let { Text(botSanitize(it)) }
                    }
                    if (row.mentor != null && row.worker != null) {
                        val plain = listing.singleModels().rows.singleOrNull { it.id == row.worker.name && it.enabled }
                        if (plain != null) {
                            TextButton(onClick = { model.pick(plain) }, enabled = !ui.saving) { Text(stringResource(R.string.none)) }
                        }
                    }
                }
            }
            listOfNotNull(row.worker, row.mentor).forEach { member ->
                if (member.efforts.orEmpty().size > 1) Text(botSanitize(member.efforts.orEmpty().joinToString(" · ")))
                val entry = modelsEntryOf(catalog.entries, member.name)
                entry?.local?.let { local ->
                    Text(modelsSize(local.byteCount, locale))
                    modelsFastestRate(local)?.let { rate ->
                        val speed = modelsTokensPerSecond(rate)
                        Text(pluralStringResource(R.plurals.models_speed, speed.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), speed, rate.device))
                    }
                }
                if (member.disclosure.isNotEmpty()) Text(botSanitize(member.disclosure), style = MaterialTheme.typography.bodySmall)
            }
            val detail = botSanitize(row.tag.detail)
            TextButton(onClick = { if (detail.isEmpty()) model.compare(row.id) else model.details(row.id) }) {
                Text(row.badge())
            }
            if (ui.detail == row.id && detail.isNotEmpty()) {
                TextButton(onClick = { model.compare(row.id) }) { Text(detail) }
            }
        }
    }
}

@Composable
private fun PickerDialog(
    title: String,
    dismiss: () -> Unit,
    onSave: (() -> Unit)? = null,
    saveLabel: String? = null,
    body: @Composable () -> Unit,
) {
    FoldSafeAlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { body() }
        },
        confirmButton = { if (onSave != null) TextButton(onClick = onSave) { Text(saveLabel ?: stringResource(id = R.string.save)) } },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(id = R.string.back)) } },
    )
}
