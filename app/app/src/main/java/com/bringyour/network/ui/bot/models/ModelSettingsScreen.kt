package com.bringyour.network.ui.bot.models

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk
import java.text.NumberFormat
import java.util.Locale

/** T49, with T62, T24 and the allowed models beside it or over it. */
@Composable
internal fun ModelSettingsScreen(
    onBack: () -> Unit,
    // T4 for a type of task
    openPicker: (String) -> Unit,
    // who can read the work
    openTiers: () -> Unit,
    openPlans: (() -> Unit)? = null,
    openTuning: (() -> Unit)? = null,
    // T69, for the person's unattended runs
    openReviewer: (() -> Unit)? = null,
    viewModel: ModelSettingsViewModel = hiltViewModel(),
) {
    val host by viewModel.host.collectAsState()
    val ui = viewModel.page.shown() ?: ModelSettingsUi(read = pageReadOf(host))
    var choosingDefault by rememberSaveable { mutableStateOf(false) }
    if (choosingDefault) {
        BackHandler { choosingDefault = false }
        PickerScreen(
            PickerTarget(pick = ui.default.key, choice = true),
            onBack = { choosingDefault = false },
            onDone = {
                choosingDefault = false
                viewModel.setDefaultEffort(it, "")
            },
        )
        return
    }
    ModelSettingsFrame(ui, viewModel, onBack, openPicker, openTiers, openDefault = { choosingDefault = true }, openPlans, openTuning, openReviewer, host)
}

/** T49 over its values. */
@Composable
internal fun ModelSettingsFrame(
    ui: ModelSettingsUi,
    actions: ModelSettingsActions,
    onBack: () -> Unit,
    openPicker: (String) -> Unit,
    openTiers: () -> Unit,
    openDefault: () -> Unit,
    openPlans: (() -> Unit)? = null,
    openTuning: (() -> Unit)? = null,
    openReviewer: (() -> Unit)? = null,
    host: SidecarHostState = SidecarHostState.Online,
) {
    var places by rememberSaveable { mutableStateOf(false) }
    val exits = ui.exitsPage
    val allow = ui.allow
    val residency = ui.residency.takeIf { places }
    val closeDetail = {
        when {
            exits != null -> actions.closeExits()
            allow != null -> actions.cancelAllowed()
            else -> {
                actions.cancelResidency()
                places = false
            }
        }
    }
    val detail: (@Composable () -> Unit)? = when {
        exits != null -> ({ ModelExitsPage(ui, exits, actions, host) })
        allow != null -> ({ ModelAllowed(ui, allow, actions, host) })
        residency != null -> ({ ModelPlaces(ui, residency, actions) { places = false } })
        else -> null
    }
    val beside = LocalWindowLayout.current.isMediumWidthOrWider
    val covered = detail != null && !beside
    if (detail != null && beside) BackHandler(onBack = closeDetail)
    KitScreen(
        title = when {
            !covered -> stringResource(R.string.models_title)
            exits != null -> stringResource(R.string.models_exits_title)
            allow != null -> stringResource(R.string.models_allow)
            else -> stringResource(R.string.models_residency)
        },
        onBack = if (covered) closeDetail else onBack,
    ) {
        KitPanes(detail = detail, onCloseDetail = closeDetail) {
            ModelSettingsList(ui, actions, host, openPicker, openTiers, openDefault, openPlans, openTuning, openReviewer) { places = true }
        }
    }
    // why it wasn't done is said in the sheet, over the page that says it too
    val refused = if (ui.errorAct == Sdk.SidecarModelActReset) ui.errorId else ""
    ui.reset?.let { ModelReset(it, refused, actions, host) }
}

@Composable
private fun ModelSettingsList(
    ui: ModelSettingsUi,
    actions: ModelSettingsActions,
    host: SidecarHostState,
    openPicker: (String) -> Unit,
    openTiers: () -> Unit,
    openDefault: () -> Unit,
    openPlans: (() -> Unit)?,
    openTuning: (() -> Unit)?,
    openReviewer: (() -> Unit)?,
    openPlaces: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val words = pageWords(ui.read, host, empty = stringResource(R.string.bot_run_models_empty), failed = stringResource(R.string.models_unread))
    val tasks = stringResource(R.string.models_picks_title)
    KitColumn {
        modelSettingsError(ui, actions)
        read(ui.read.shown, words, actions::refresh, skeletonRows = 6) {
            if (ui.unreadable) return@read
            title(tasks, "tasks")
            rows(ui.picks, { "task:" + it.task }) { pick ->
                KitRow(
                    title = stringResource(modelTaskWords(pick.task)),
                    pill = tierPill(pick.tierId),
                    supporting = modelPickWords(pick),
                    end = KitEnd.Go(),
                    onClick = { openPicker(pick.task) },
                )
            }
            group("default") { DefaultModel(ui, actions, openDefault) }
            group("rules") { ModelRules(ui, actions, locale, openTiers, openReviewer, openPlaces) }
            ui.cache?.let { cache ->
                block("cache") { ModelCache(cache, ui.canChange, actions, locale) }
            }
            ui.search?.let { search ->
                group("search") { ModelSearchEngine(search, ui.canChange, actions, locale) }
            }
            group("more") {
                if (openTuning != null) KitRow(stringResource(R.string.tuning_title), end = KitEnd.Go(), onClick = openTuning)
                if (openPlans != null) KitRow(stringResource(R.string.account_plans), end = KitEnd.Go(), onClick = openPlans)
                KitRow(stringResource(R.string.picker_reset), enabled = ui.canChange, onClick = actions::openReset)
            }
        }
    }
}

/** What runs where a type of task has no pick, and how hard it thinks. */
@Composable
private fun DefaultModel(ui: ModelSettingsUi, actions: ModelSettingsActions, openDefault: () -> Unit) {
    val default = ui.default
    KitRow(
        title = stringResource(R.string.models_default),
        pill = tierPill(default.tierId),
        supporting = if (default.uses == Sdk.SidecarModelUsesNone) {
            stringResource(R.string.models_allow_none)
        } else {
            kitFacts(
                default.name,
                if (default.local) stringResource(R.string.picker_free) else null,
                if (default.unavailable) stringResource(R.string.picker_group_gone) else null,
            )
        },
        enabled = ui.canChange,
        end = KitEnd.Go(),
        onClick = openDefault,
    )
    if (default.uses == Sdk.SidecarModelUsesDefault && default.efforts.isNotEmpty()) {
        KitRow(
            title = stringResource(R.string.models_effort),
            enabled = ui.canChange,
            end = KitEnd.Menu(
                default.efforts.map { effort -> KitAction(effort) { actions.setDefaultEffort(default.key, effort) } },
                default.effort.ifEmpty { stringResource(R.string.models_effort) },
            ),
            supporting = default.effort.ifEmpty { null },
        )
    }
}

/** What the person lets their models do: who may read the work, which run, where, and how their calls leave. */
@Composable
private fun ModelRules(
    ui: ModelSettingsUi,
    actions: ModelSettingsActions,
    locale: Locale,
    openTiers: () -> Unit,
    openReviewer: (() -> Unit)?,
    openPlaces: () -> Unit,
) {
    KitRow(
        stringResource(R.string.model_tiers_page),
        supporting = if (ui.tiersOffCount == 0) null else pluralStringResource(R.plurals.model_tiers_off_count, ui.tiersOffCount, ui.tiersOffCount),
        end = KitEnd.Go(),
        onClick = openTiers,
    )
    ui.exits.firstOrNull()?.let { every ->
        val own = ui.exits.drop(1).count { it.own }
        KitRow(
            stringResource(R.string.models_exits_row),
            supporting = kitFacts(modelExitWords(every.kind, every.target, locale), if (own == 0) null else "+$own"),
            end = KitEnd.Go(),
            onClick = { actions.openExits("") },
        )
    }
    ui.residencySaved?.let { saved ->
        KitRow(
            stringResource(R.string.models_residency),
            supporting = modelResidencyWords(saved, locale),
            end = KitEnd.Go(),
            onClick = openPlaces,
        )
    }
    if (openReviewer != null) KitRow(stringResource(R.string.programs_reviewer), end = KitEnd.Go(), onClick = openReviewer)
    KitRow(
        stringResource(R.string.models_allow),
        supporting = when {
            ui.allowsEvery -> stringResource(R.string.models_allow_every)
            ui.allowedCount == 0 -> stringResource(R.string.models_allow_none)
            else -> pluralStringResource(R.plurals.models_allow_some, ui.allowedCount, ui.allowedCount)
        },
        enabled = ui.canChange,
        end = KitEnd.Go(),
        onClick = actions::editAllowed,
    )
}

@Composable
private fun ModelCache(cache: ModelCacheUi, enabled: Boolean, actions: ModelSettingsActions, locale: Locale) {
    val percent = NumberFormat.getPercentInstance(locale)
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        KitSectionTitle(stringResource(R.string.models_cache_longer))
        KitChoice(
            listOf(
                KitOption(Sdk.SidecarModelCacheAuto, stringResource(R.string.auto), enabled = enabled),
                KitOption(Sdk.SidecarModelCacheOff, stringResource(R.string.off), enabled = enabled),
            ),
            cache.mode,
            actions::setCacheLonger,
        )
        if (cache.line.isNotEmpty()) KitNote(cache.line)
        if (cache.shares.isNotEmpty()) {
            KitGroup {
                cache.shares.forEach { share ->
                    KitRow(
                        share.name,
                        supporting = modelLines(share.fullNames, stringResource(R.string.models_cache_share)),
                        end = KitEnd.Value(percent.format(share.basisPoints / 10_000.0)),
                    )
                }
            }
        }
    }
}

/** Who web searches go to: its row, and the sheet with what each choice means. */
@Composable
private fun ModelSearchEngine(search: ModelSearchEnginesUi, enabled: Boolean, actions: ModelSettingsActions, locale: Locale) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.models_search_engine)
    KitRow(title, enabled = enabled, end = KitEnd.Go(searchEngineName(search.chosen, search.rows)), onClick = { choosing = true })
    if (!choosing) return
    KitSheet(title = title, onDismiss = { choosing = false }) {
        ModelSearchEngineChoice(search, enabled, locale) { engine ->
            choosing = false
            if (engine != search.chosen) actions.setSearchEngine(engine)
        }
    }
}

/** The choices, each with whom a search then goes to. One that can't be chosen says why, in its place. */
@Composable
internal fun ModelSearchEngineChoice(search: ModelSearchEnginesUi, enabled: Boolean, locale: Locale, onChoose: (engine: String) -> Unit) = KitGroup {
    search.rows.forEach { row ->
        KitRow(
            title = kitFacts(
                searchEngineName(row.id, search.rows),
                searchPrice(row.usdPerSearch, locale)?.let { stringResource(R.string.models_search_engine_price, it) },
            ).orEmpty(),
            supporting = searchEngineNote(row, search),
            supportingLines = KIT_WHOLE,
            enabled = enabled && row.stateId.isEmpty(),
            end = KitEnd.Choice(row.id == search.chosen),
            selected = row.id == search.chosen,
            onClick = { onChoose(row.id) },
        )
    }
}

@Composable
private fun searchEngineName(id: String, rows: List<ModelSearchEngineUi>): String =
    if (id == Sdk.SidecarModelSearchEngineAuto) stringResource(R.string.models_search_engine_auto) else pageName(rows.firstOrNull { it.id == id }?.name.orEmpty().ifEmpty { id })

/** Whom a search goes to with this choice: with Automatic the second of two may read it as well as the first. */
@Composable
private fun searchEngineNote(row: ModelSearchEngineUi, search: ModelSearchEnginesUi): String? {
    val name = pageName(row.name.ifEmpty { row.id })
    if (row.id == Sdk.SidecarModelSearchEngineAuto) {
        val asked = search.asked.map { pageName(it.name) }
        return when (asked.size) {
            0 -> null
            1 -> stringResource(R.string.models_search_engine_one_note, asked[0])
            else -> stringResource(R.string.models_search_engine_auto_note, asked[0], asked[1])
        }
    }
    return when (row.stateId) {
        "" -> stringResource(R.string.models_search_engine_one_note, name)
        Sdk.SidecarModelSearchEngineTeamOff -> stringResource(R.string.models_search_engine_team_off, name)
        // the person's own setting, or their team's: it says which one, and where that is
        Sdk.SidecarModelSearchEngineTierOff -> tierPill(row.tierId)?.let { stringResource(R.string.models_search_engine_tier_off, it.text) }
            ?: stringResource(R.string.models_search_engine_not_offered, name)
        // any other reason of a later version: it can't be chosen now
        else -> stringResource(R.string.models_search_engine_not_offered, name)
    }
}

/** What Reset picks for each type of task, read before the one press that does it. */
@Composable
internal fun ModelReset(review: ModelResetUi, errorId: String, actions: ModelSettingsActions, host: SidecarHostState) {
    // who would see the work next is in it, to the last line
    val asked = rememberKitAsked(remember(review.rows) { review.rows.joinToString("\n") })
    KitSheet(
        title = stringResource(R.string.picker_reset),
        onDismiss = actions::cancelReset,
        asked = asked,
        foot = {
            val told = if (review.changed) Sdk.SidecarModelErrorChanged else errorId
            if (told.isNotEmpty()) KitNote(stringResource(modelErrorWords(Sdk.SidecarModelActReset, told)), Modifier.padding(bottom = KitSpace.s))
            KitButton(
                KitAction(stringResource(R.string.picker_reset), enabled = review.revision.isNotEmpty() && asked.read) { actions.confirmReset(review.revision) },
                KitWeight.Primary,
                fill = true,
                busy = review.saving,
            )
            KitButton(KitAction(stringResource(R.string.cancel), onClick = actions::cancelReset), KitWeight.Text)
        },
    ) {
        when {
            review.rows.isNotEmpty() -> KitGroup {
                review.rows.forEach { row ->
                    KitRow(
                        title = stringResource(modelTaskWords(row.task)),
                        pill = tierPill(row.tierId),
                        supporting = kitFacts(
                            row.name,
                            if (row.local && row.free) stringResource(R.string.picker_free) else row.price,
                            if (row.local || row.tierId.isNotEmpty()) null else row.privacy,
                            *row.disclosures.toTypedArray(),
                        ),
                    )
                }
            }
            review.read.isLoading -> KitSkeleton(4)
            else -> KitMessage(
                pageWords(review.read, host, stringResource(R.string.bot_run_models_empty), stringResource(R.string.models_unread)).failed,
                action = KitAction(stringResource(R.string.retry), onClick = actions::refresh).takeIf { review.read.shown.retry },
                inCard = true,
            )
        }
    }
}

/** Why nothing can run, and why the last act wasn't done until the person has read it. */
internal fun KitColumnScope.modelSettingsError(ui: ModelSettingsUi, actions: ModelSettingsActions) {
    if (ui.unreadable) {
        block("unreadable") { KitMessage(kitFacts(stringResource(R.string.models_unreadable), ui.unreadableReason).orEmpty(), inCard = true) }
    }
    if (ui.errorId.isEmpty()) return
    block("error") {
        KitMessage(
            stringResource(modelErrorWords(ui.errorAct, ui.errorId)),
            action = KitAction(stringResource(R.string.got_it), onClick = actions::clearError),
            inCard = true,
        )
    }
}
