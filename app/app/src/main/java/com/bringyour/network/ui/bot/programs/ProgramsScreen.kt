package com.bringyour.network.ui.bot.programs

import android.icu.text.ListFormatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.bot.balance.computeBalanceMoney
import com.bringyour.network.ui.bot.models.PickerScreen
import com.bringyour.network.ui.bot.models.PickerTarget
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

internal const val PROGRAMS_ROW_TAG = "programs_row"

/**
 * T13 (DESIGN-UI T13) over [viewModel]: the member's programs, running and
 * scheduled ones first, then favorites, then recent, then the rest, each row
 * with its name, its agents running and in all, where they run, today's
 * spend, its next scheduled run and its status (ProgramRowStatus).
 */
@Composable
internal fun ProgramsPage(
    viewModel: ProgramsViewModel,
    onBack: () -> Unit,
    onRun: (String, String) -> Unit,
    onAgent: (String) -> Unit,
    onTalk: ((String) -> Unit)?,
    openProblem: ((programId: String, threadId: String) -> Unit)? = null,
    openTemplateUpdate: OpenTemplateUpdate? = null,
) {
    LifecycleResumeEffect(viewModel) {
        viewModel.show()
        onPauseOrDispose { viewModel.hide() }
    }
    val skills = viewModel.model.skills
    val skillPage = skills.page
    if (skillPage != null) {
        SkillScreen(skillPage, skills, onTalk)
        return
    }
    val templates = viewModel.model.templates
    val page = templates.page
    if (page != null) {
        TemplateScreen(page, templates) { task, back, choose ->
            PickerScreen(PickerTarget(task = task, choice = true), onBack = back, onDone = choose)
        }
        return
    }
    ProgramsFrame(
        viewModel.model.ui, viewModel.actions, onBack, onRun = onRun, onAgent = onAgent,
        openProblem = openProblem,
        openTemplateUpdate = openTemplateUpdate ?: { program, entry, template, repository, version, proposal ->
            templates.open(TemplateUpgrade(program, entry, template, repository, version, proposal))
        },
        openTemplates = { templates.open() },
        openSkills = { skills.open() },
        imports = skills,
        openTemplateDrafts = { templates.open(it) },
        openTemplateChecks = templates::checks,
        openTemplateReport = templates::report,
    )
}

/** T13 in its frame, drawn from state alone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProgramsFrame(
    ui: ProgramsUi,
    actions: ProgramsActions,
    onBack: () -> Unit,
    zone: ZoneId = ZoneId.systemDefault(),
    onRun: (String, String) -> Unit = { _, _ -> },
    onAgent: (String) -> Unit = {},
    openProblem: ((programId: String, threadId: String) -> Unit)? = null,
    openTemplateUpdate: OpenTemplateUpdate? = null,
    openTemplates: (() -> Unit)? = null,
    openSkills: (() -> Unit)? = null,
    openTemplateChecks: ((String) -> Unit)? = null,
    openTemplateReport: ((String) -> Unit)? = null,
    openTemplateDrafts: ((TemplateUpgrade) -> Unit)? = null,
    imports: SkillPageModel? = null,
) {
    val programs = actions.programs
    val selection = ui.selection
    val pickFile = rememberProgramFilePicker(programs, selection)
    val back: () -> Unit = { if (selection != null) programs.back(selection) else onBack() }
    BackHandler(enabled = selection != null, onBack = back)
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(id = R.string.bot_programs_title),
                        style = TopBarTitleTextStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = back, modifier = Modifier.focusRing(shape = CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(id = R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
            )
        },
    ) { padding ->
        val body = Modifier.padding(padding).fillMaxSize()
        val host = ui.host
        if (host != null) {
            ProgramsHostWords(host, body)
            return@Scaffold
        }
        if (selection != null) {
            ProgramDetailScreen(
                selection, programs, ui.list, zone, onRun, onAgent, body.tabletReadableColumn(), pickFile,
                openProblem, openTemplateUpdate, openTemplateChecks, openTemplateReport, openTemplateDrafts,
            )
            return@Scaffold
        }
        LazyColumn(
            modifier = body.tabletReadableColumn(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (imports != null && imports.imports.isNotEmpty()) {
                item(key = "installed-imports") { InstalledSkills(imports) }
            }
            when (val list = ui.list) {
                ProgramsPart.Loading -> item(key = "loading") { ProgramsProgress() }
                ProgramsPart.Failed -> item(key = "failed") {
                    ProgramsFailed(stringResource(id = R.string.programs_failed), actions::retry)
                }
                is ProgramsPart.Ready -> {
                    if (openTemplates != null) {
                        item(key = "templates") {
                            TextButton(onClick = openTemplates) { Text(stringResource(R.string.templates)) }
                        }
                    }
                    if (openSkills != null) {
                        item(key = "skills") {
                            TextButton(onClick = openSkills) { Text(stringResource(R.string.skills_featured)) }
                        }
                    }
                    item(key = "import") {
                        TextButton(onClick = programs::importFile) { Text(stringResource(R.string.programs_import)) }
                    }
                    if (list.partial) {
                        item(key = "partial") { ProgramsFailed(stringResource(id = R.string.programs_partial), actions::retry) }
                    }
                    if (list.sections.isEmpty() && list.external.isEmpty()) {
                        item(key = "empty") { ProgramsQuiet(stringResource(id = R.string.programs_empty)) }
                    }
                    list.sections.forEach { section ->
                        item(key = "section-" + section.section.name) { ProgramsSectionTitle(section.section) }
                        section.rows.forEach { row ->
                            item(key = "row-" + row.row.programId) {
                                ProgramsRowCard(row, zone, programs, onRun)
                            }
                        }
                    }
                    if (list.external.isNotEmpty()) {
                        item(key = "external") {
                            Text(stringResource(R.string.programs_external), modifier = Modifier.semantics { heading() })
                        }
                        list.external.forEach { agent ->
                            item(key = "external-" + agent.name) {
                                Column(Modifier.fillMaxWidth().clickable { onAgent(agent.name) }.padding(12.dp)) {
                                    Text(agent.name, style = MaterialTheme.typography.titleMedium)
                                    val active = if (agent.running) stringResource(R.string.bot_run_tool_running) else null
                                    val place = when (agent.place?.kind) {
                                        ProgramPlaceKind.THIS_DEVICE -> stringResource(R.string.programs_place_this_device)
                                        ProgramPlaceKind.DEVICE -> agent.place.name.ifBlank { stringResource(R.string.programs_place_device) }
                                        ProgramPlaceKind.ENCLAVE -> stringResource(R.string.programs_place_enclave)
                                        null -> null
                                    }
                                    ProgramsQuiet(listOfNotNull(agent.harness, agent.model, active, place).joinToString(" · "))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgramsHostWords(host: SidecarHostState, modifier: Modifier) {
    val words = sidecarStateWords(host)
    Column(
        modifier = modifier.padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(id = words.lineId), style = MaterialTheme.typography.bodyMedium, color = TextMuted)
    }
}

@Composable
internal fun ProgramsProgress() {
    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp, color = TextMuted)
    }
}

@Composable
internal fun ProgramsQuiet(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = TextMuted, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
}

@Composable
internal fun ProgramsFailed(text: String, onRetry: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = TextOnBackground, modifier = Modifier.weight(1f))
        TextButton(onClick = onRetry) { Text(stringResource(id = R.string.retry)) }
    }
}

@Composable
private fun ProgramsSectionTitle(section: ProgramsSection) {
    Text(
        stringResource(
            id = when (section) {
                ProgramsSection.RUNNING -> R.string.programs_section_running
                ProgramsSection.SCHEDULED -> R.string.programs_section_scheduled
                ProgramsSection.FAVORITES -> R.string.programs_section_favorites
                ProgramsSection.RECENT -> R.string.programs_section_recent
                ProgramsSection.OTHER -> R.string.programs_section_other
            },
        ),
        style = MaterialTheme.typography.labelMedium,
        color = TextMuted,
        modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() },
    )
}

/** The row opens the page. Needs you opens exactly the run that supplied that status. */
@Composable
private fun ProgramsRowCard(
    row: ProgramsUiRow,
    zone: ZoneId,
    programs: ProgramActions,
    onRun: (String, String) -> Unit,
) {
    val program = row.row
    val locale = LocalConfiguration.current.locales[0]
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(PROGRAMS_ROW_TAG)
            .border(1.dp, MainBorderBase, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { programs.open(program) }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                program.name,
                style = MaterialTheme.typography.titleMedium,
                color = TextOnBackground,
                modifier = Modifier.weight(1f),
            )
            if (program.favorite) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    Icons.Filled.Star,
                    contentDescription = stringResource(id = R.string.programs_favorite),
                    tint = TextMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (program.problemCount > 0) {
            Text(
                stringResource(id = R.string.programs_open_problems) + " · " + program.problemCount,
                style = MaterialTheme.typography.bodySmall,
                color = TextOnBackground,
            )
        }
        Text(programsRowFacts(program, locale), style = MaterialTheme.typography.bodySmall, color = TextMuted)
        programsScheduleWords(program, locale, zone)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        val run = row.needsRun
        ProgramRowStatus(row.status, if (run == null) Modifier else Modifier.clickable { onRun(run, program.name) })
        ProgramSource(program)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            for (action in listOf(ProgramAction.FAVORITE, ProgramAction.EXPORT, ProgramAction.SHARE, ProgramAction.SCHEDULE, ProgramAction.STOP)) {
                if (action == ProgramAction.STOP && program.agentsRunning == 0) continue
                if (action == ProgramAction.SCHEDULE && !program.trusted) continue
                TextButton(onClick = { programs.open(program, action) }) {
                    Text(programActionTitle(action, program))
                }
            }
        }
    }
}

/** The row's facts: its agents running and in all, where they run, and today's spend where it was read. */
@Composable
internal fun programsRowFacts(program: ProgramRow, locale: Locale): String {
    val agents = pluralStringResource(
        R.plurals.programs_row_agents,
        program.agentsTotal,
        program.agentsRunning,
        program.agentsTotal,
    )
    val places = program.places.map { place ->
        when (place.kind) {
            ProgramPlaceKind.THIS_DEVICE -> stringResource(id = R.string.programs_place_this_device)
            ProgramPlaceKind.DEVICE -> place.name.ifEmpty { stringResource(id = R.string.programs_place_device) }
            ProgramPlaceKind.ENCLAVE -> stringResource(id = R.string.programs_place_enclave)
        }
    }.distinct()
    val spend = program.spendTodayNanoUsd?.let {
        stringResource(id = R.string.programs_row_spend_today, computeBalanceMoney(it, locale))
    }
    val where = places.takeIf { it.isNotEmpty() }?.let { ListFormatter.getInstance(locale).format(it) }
    return listOfNotNull(agents, where, spend).joinToString(" · ")
}

/** Its schedule's line: paused, or its next run; null with neither. */
@Composable
internal fun programsScheduleWords(program: ProgramRow, locale: Locale, zone: ZoneId): String? {
    if (program.schedulePaused) return stringResource(id = R.string.programs_row_schedule_paused)
    val next = program.nextRunMillis ?: return null
    val time = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale)
        .format(Instant.ofEpochMilli(next).atZone(zone))
    return stringResource(id = R.string.programs_row_next_run, time)
}
