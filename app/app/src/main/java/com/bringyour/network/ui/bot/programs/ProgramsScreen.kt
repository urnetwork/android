package com.bringyour.network.ui.bot.programs

import android.icu.text.ListFormatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.goapps.GoAppNew
import com.bringyour.network.ui.bot.goapps.GoAppsActions
import com.bringyour.network.ui.bot.goapps.GoAppsUi
import com.bringyour.network.ui.bot.goapps.goApps
import com.bringyour.network.ui.bot.goapps.goAppsText
import com.bringyour.network.ui.bot.goapps.shows
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitChip
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFilters
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSearchAgain
import com.bringyour.network.ui.kit.KitSection
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitFolds
import com.bringyour.network.ui.theme.ConnectShapeHover
import com.bringyour.sdk.Sdk
import java.util.Locale

/** What the program list asks its controller for, and the pages it opens. */
internal interface ProgramsActions {
    fun refresh() = Unit
    fun older() = Unit
    fun newer() = Unit
    fun atNewest(atNewest: Boolean) = Unit
    fun search(text: String) = Unit
    fun filter(activityId: String, kindId: String, placeId: String) = Unit
    fun favorite(program: ProgramItem, on: Boolean) = Unit
    fun stop(program: ProgramItem) = Unit
}

/** Where a program's row leads. */
internal interface ProgramsLinks {
    fun program(programId: String) = Unit
    fun plan(programId: String, runId: String) = Unit
    fun run(runId: String, name: String) = Unit
    fun schedule(programId: String) = Unit
    fun export(programId: String) = Unit
    fun share(programId: String) = Unit
    fun templates() = Unit
    fun importFile() = Unit
    fun skills() = Unit
    fun importLink() = Unit
    fun agent(name: String) = Unit

    // the Go apps on a page of their own, where a hundred programs stand over them
    fun goApps() = Unit
}

/**
 * T13 in its frame, drawn from state alone: every program, what works or
 * waits first. A row opens the program, its bar the plan, and Needs you the
 * run that asked. Under them stand the person's Go apps, a second group with
 * its own heading, which have no agents (owner decision 1201).
 */
@Composable
internal fun ProgramsFrame(
    ui: ProgramsUi?,
    host: SidecarHostState,
    actions: ProgramsActions,
    links: ProgramsLinks,
    onBack: () -> Unit,
    // the program whose page is open beside the list
    selected: String? = null,
    goApps: GoAppsUi? = null,
    goActions: GoAppsActions = object : GoAppsActions {},
    // or the Go app whose page is
    selectedGoApp: String? = null,
) {
    val read = ui?.read ?: pageReadOf(host)
    val goText = goAppsText(goApps, host)
    val words = pageWords(
        read = read,
        host = host,
        empty = stringResource(R.string.programs_empty),
        failed = stringResource(R.string.programs_failed),
    ).copy(emptyAction = KitAction(stringResource(R.string.programs_new_template), onClick = links::templates))
    var stopping by remember { mutableStateOf<ProgramItem?>(null) }
    var newGoApp by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(ui?.search.orEmpty())) }
    KitSearchAgain(ui?.search?.takeIf { ui.canSearch }, { query.text }, actions::search)
    val names = programGroupNames()
    val partial = stringResource(R.string.programs_partial)
    val none = stringResource(R.string.programs_none_found, ui?.search.orEmpty())
    val external = stringResource(R.string.programs_external)
    val row: @Composable (ProgramItem) -> Unit = { program ->
        ProgramRow(program, program.key == selected, actions, links) { stopping = program }
    }
    val head: KitColumnScope.() -> Unit = {
        if (ui != null && ui.canSearch) {
            block("search") {
                KitSearch(query, { query = it; actions.search(it.text) }, stringResource(R.string.programs_search))
            }
            block("filters") { ProgramFilters(ui, actions) }
        }
        read(read.shown, words, onRetry = actions::refresh, skeletonRows = 5) {
            if (ui != null && (ui.partial || ui.statusFailed)) note(partial)
            if (ui != null && ui.found == 0L && 0L < ui.count) note(none)
        }
    }
    KitScreen(
        title = stringResource(R.string.bot_programs_title),
        onBack = onBack,
        action = KitAction(stringResource(R.string.programs_new_template), icon = Icons.Filled.Add, onClick = links::templates),
        overflow = listOfNotNull(
            if (goApps?.canMake == true) KitAction(stringResource(R.string.go_app_new), onClick = { newGoApp = true }) else null,
            KitAction(stringResource(R.string.programs_import_file), onClick = links::importFile),
            KitAction(stringResource(R.string.skills_featured), onClick = links::skills),
            KitAction(stringResource(R.string.skills_link), onClick = links::importLink),
        ),
    ) {
        if (ui != null && ui.large) {
            KitWindowList(
                window = ui.rows,
                failed = words.failed,
                onOlder = actions::older,
                onNewer = actions::newer,
                onFollowing = actions::atNewest,
                groupTitle = { names[it].orEmpty() },
                head = {
                    head()
                    // nobody finds them under the last of so many programs
                    if (goApps.shows) group("go-apps") { GoAppsLink(goApps, goText.title, links::goApps) }
                },
                row = row,
            )
        } else {
            val folds = rememberKitFolds((ui?.count ?: 0).toInt())
            KitColumn {
                head()
                if (ui == null) return@KitColumn
                sections(ui.sections(names), folds, key = { it.key }, selected = { it.key == selected }, row = row)
                if (ui.external.isNotEmpty()) {
                    title(external)
                    rows(ui.external, key = { "external:" + it.name }) { ExternalRow(it) { links.agent(it.name) } }
                }
                goApps(goApps, goText, goActions, selectedGoApp)
            }
        }
    }
    GoAppNew(goApps?.make, newGoApp, goActions) { newGoApp = false }
    stopping?.let { program ->
        KitConfirm(
            title = stringResource(R.string.programs_stop_title, untrusted(program.name)),
            body = stringResource(R.string.programs_stop_local),
            confirm = KitAction(stringResource(R.string.bot_run_stop), danger = true) {
                stopping = null
                actions.stop(program)
            },
            onDismiss = { stopping = null },
        )
    }
}

/** The way to the Go apps from a long list of programs, with how many there are and how many wait. */
@Composable
private fun GoAppsLink(goApps: GoAppsUi?, title: String, onOpen: () -> Unit) {
    val waiting = goApps?.needsYou ?: 0
    KitRow(
        title = title,
        supporting = if (waiting == 0L) null else stringResource(R.string.program_status_needs_you, kitCount(waiting)),
        end = KitEnd.Go(kitCount(goApps?.count ?: 0)),
        onClick = onOpen,
    )
}

// the groups in the sdk's order, each with its rows
private fun ProgramsUi.sections(names: Map<String, String>): List<KitSection<ProgramItem>> {
    val byGroup = rows.rows.groupBy { it.group }
    return groups.map { KitSection(it.id, names[it.id].orEmpty(), byGroup[it.id].orEmpty(), it.urgent) }
}

/** The names of the list's groups: by section in a short list, by what they do in a longer one. */
@Composable
private fun programGroupNames(): Map<String, String> = mapOf(
    Sdk.SidecarProgramSectionRunning to stringResource(R.string.programs_section_running),
    Sdk.SidecarProgramSectionScheduled to stringResource(R.string.programs_section_scheduled),
    Sdk.SidecarProgramSectionFavorites to stringResource(R.string.programs_section_favorites),
    Sdk.SidecarProgramSectionRecent to stringResource(R.string.programs_section_recent),
    Sdk.SidecarProgramSectionOther to stringResource(R.string.programs_section_other),
    Sdk.SidecarProgramNeedsYou to stringResource(R.string.programs_group_needs_you),
    Sdk.SidecarProgramActive to stringResource(R.string.program_status_working),
    Sdk.SidecarProgramIdle to stringResource(R.string.program_status_idle),
    Sdk.SidecarProgramOffline to stringResource(R.string.program_status_offline),
    Sdk.SidecarProgramNotRunning to stringResource(R.string.programs_group_not_running),
    Sdk.SidecarProgramUnknown to stringResource(R.string.program_status_unavailable),
)

// one of each kind at a time, as the sdk filters by
@Composable
private fun ProgramFilters(ui: ProgramsUi, actions: ProgramsActions) {
    val names = programGroupNames()
    val activities = ui.groups.map { KitOption("a:" + it.id, names[it.id].orEmpty() + " " + it.count) }
    val kinds = listOf(
        Sdk.SidecarProgramKindPrompt to R.string.programs_prompt,
        Sdk.SidecarProgramKindTemplate to R.string.templates,
        Sdk.SidecarProgramKindImport to R.string.programs_imported,
        Sdk.SidecarProgramKindDerived to R.string.programs_derived,
    ).map { (id, name) -> KitOption("k:$id", stringResource(name)) }
    val places = listOf(
        Sdk.SidecarProgramPlaceThisDevice to R.string.manage_devices_this_device,
        Sdk.SidecarProgramPlaceDevice to R.string.programs_place_device,
        Sdk.SidecarProgramPlaceEnclave to R.string.programs_place_enclave,
    ).map { (id, name) -> KitOption("p:$id", stringResource(name)) }
    KitFilters(
        options = activities + kinds + places,
        selected = setOf("a:" + ui.activityId, "k:" + ui.kindId, "p:" + ui.placeId),
        onToggle = { key ->
            val id = key.drop(2)
            when (key.take(1)) {
                "a" -> actions.filter(if (id == ui.activityId) "" else id, ui.kindId, ui.placeId)
                "k" -> actions.filter(ui.activityId, if (id == ui.kindId) "" else id, ui.placeId)
                else -> actions.filter(ui.activityId, ui.kindId, if (id == ui.placeId) "" else id)
            }
        },
    )
}

@Composable
private fun ProgramRow(
    program: ProgramItem,
    selected: Boolean,
    actions: ProgramsActions,
    links: ProgramsLinks,
    onStop: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val name = untrusted(program.name)
    val running = 0 < program.agentsRunning
    // the whole program is one row of the list: chosen, all of it is marked
    Column(if (selected) Modifier.background(ConnectShapeHover).semantics { this.selected = true } else Modifier) {
        KitRow(
            title = name,
            supporting = kitFacts(
                if (program.failedId.isEmpty()) null else stringResource(R.string.connected_apps_unconfirmed),
                if (program.favorite && program.group != Sdk.SidecarProgramSectionFavorites) stringResource(R.string.programs_favorite) else null,
                // where any other came from is on its own page
                if (program.kindId == Sdk.SidecarProgramKindImport) programFrom(program.kindId, program.source) else null,
                // in place of what it does: it does nothing until a text is kept
                if (program.notChecked) stringResource(R.string.programs_not_checked) else null,
                // no agents and no spend say nothing of a program that isn't running
                if (running && !program.notChecked) programAgents(program.agentsRunning, program.agentsTotal, program.places, locale) else null,
                program.spendTodayNanoUsd?.takeIf { !program.notChecked && (running || 0 < it) }?.let {
                    stringResource(R.string.programs_row_spend_today, kitMoney(it, KitMoney.Balance, locale))
                },
                if (program.notChecked) null else programNext(program.schedulePaused, program.nextRunAtMillis, locale),
                if (program.problemCount == 0L) null else {
                    stringResource(R.string.bot_sessions_group_count, stringResource(R.string.programs_open_problems), program.problemCount.toInt())
                },
                if (program.status.isRun || program.notChecked) null else workProgressWords(program.status),
            ),
            end = if (program.makingId == Sdk.SidecarProgramActStop) {
                KitEnd.Busy(stringResource(R.string.bot_run_stop))
            } else {
                KitEnd.Menu(programRowActions(program, actions, links, onStop), stringResource(R.string.burner_more) + " · " + name)
            },
            onClick = { links.program(program.key) },
        )
        if (program.status.isRun && !program.notChecked) {
            WorkStatusLines(
                program.status,
                Modifier
                    .clickable(onClickLabel = stringResource(R.string.bot_work_open_plan), role = Role.Button) {
                        links.plan(program.key, program.runId)
                    }
                    .padding(horizontal = KitSpace.edge)
                    .padding(bottom = if (0 < program.status.needsYou) 0.dp else KitSpace.m),
            )
        }
        if (0 < program.status.needsYou) NeedsYou(program.status.needsYou) { links.run(program.runId, program.name) }
    }
}

/** How many things wait for the person, which opens the run that asked. */
@Composable
internal fun NeedsYou(count: Long, onOpen: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    Box(
        Modifier
            .heightIn(min = KitSpace.target)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(start = KitSpace.edge, end = KitSpace.edge, bottom = KitSpace.m),
        // under the status it belongs to: the rest of its touch reaches up
        contentAlignment = Alignment.BottomStart,
    ) {
        KitChip(stringResource(R.string.program_status_needs_you, locale.count(count)), KitTone.Caution)
    }
}

@Composable
private fun programRowActions(
    program: ProgramItem,
    actions: ProgramsActions,
    links: ProgramsLinks,
    onStop: () -> Unit,
): List<KitAction> = listOfNotNull(
    KitAction(
        stringResource(if (program.favorite) R.string.remove_from_favorites else R.string.add_to_favorites),
        enabled = program.makingId.isEmpty(),
    ) { actions.favorite(program, !program.favorite) },
    KitAction(stringResource(R.string.programs_export)) { links.export(program.key) },
    KitAction(stringResource(R.string.share)) { links.share(program.key) },
    if (program.canSchedule) KitAction(stringResource(R.string.programs_schedule)) { links.schedule(program.key) } else null,
    if (program.canStop) KitAction(stringResource(R.string.bot_run_stop), danger = true, onClick = onStop) else null,
)

/** Where a program came from: "From a prompt", or its kind and the source's own words. */
@Composable
internal fun programFrom(kindId: String, source: String): String? {
    val kind = when (kindId) {
        Sdk.SidecarProgramKindPrompt -> stringResource(R.string.programs_prompt)
        Sdk.SidecarProgramKindTemplate -> null
        Sdk.SidecarProgramKindImport -> stringResource(R.string.programs_imported)
        Sdk.SidecarProgramKindDerived -> stringResource(R.string.programs_derived)
        else -> null
    }
    return kitFacts(kind, untrusted(source))
}

/** "2 of 3 agents running · This device and nas". */
@Composable
internal fun programAgents(running: Long, total: Long, places: List<ProgramPlaceUi>, locale: Locale): String? = kitFacts(
    pluralStringResource(R.plurals.programs_row_agents, total.toInt(), running.toInt(), total.toInt()),
    places.map { programPlace(it) }.distinct().takeIf { it.isNotEmpty() }?.let { ListFormatter.getInstance(locale).format(it) },
)

@Composable
internal fun programPlace(place: ProgramPlaceUi): String = untrusted(place.name).ifEmpty {
    stringResource(
        when (place.kindId) {
            Sdk.SidecarProgramPlaceThisDevice -> R.string.manage_devices_this_device
            Sdk.SidecarProgramPlaceEnclave -> R.string.programs_place_enclave
            else -> R.string.programs_place_device
        },
    )
}

/** When its schedule runs it next, or that a run of the schedule waits on the person. */
@Composable
internal fun programNext(paused: Boolean, nextRunAtMillis: Long, locale: Locale): String? = when {
    paused -> stringResource(R.string.programs_row_schedule_paused)
    nextRunAtMillis == 0L -> null
    else -> stringResource(R.string.programs_row_next_run, programTime(nextRunAtMillis, locale))
}

/** An agent of no program. Its row opens the agent's card (T8). */
@Composable
private fun ExternalRow(agent: ProgramExternal, onOpen: () -> Unit) {
    KitRow(
        title = untrusted(agent.name),
        supporting = kitFacts(untrusted(agent.harness), untrusted(agent.model), agent.place?.let { programPlace(it) }),
        end = if (agent.running) KitEnd.Status(KitDot.Working, stringResource(R.string.program_status_working)) else KitEnd.Go(),
        onClick = onOpen,
    )
}
