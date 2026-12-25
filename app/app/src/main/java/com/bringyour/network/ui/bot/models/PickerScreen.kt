package com.bringyour.network.ui.bot.models

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFilters
import com.bringyour.network.ui.kit.KitFolds
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitPillLine
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitRowIcon
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSection
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitFolds
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.sdk.Sdk
import java.math.BigDecimal
import java.util.Locale

/** Where T4 leads besides its own pages, null for a way this picker doesn't have. */
internal class PickerRoutes(
    // T49, only for the person's own picks
    val settings: (() -> Unit)? = null,
    // A6 and T61, to connect a plan
    val plans: (() -> Unit)? = null,
    val google: (() -> Unit)? = null,
    // the page of one of the person's own provider keys, of "" where one is added
    val key: ((key: String) -> Unit)? = null,
    // T60
    val providers: (() -> Unit)? = null,
    // the person's computers, one of which can run the work
    val computers: (() -> Unit)? = null,
    // who can read the work, with a switch for each tier
    val tiers: (() -> Unit)? = null,
    // the review of a task for an open harness, by its offer
    val session: ((String) -> Unit)? = null,
)

/**
 * T4, for [target]. [onDone] is called once a program's pick is saved or the
 * caller's model chosen, with its name; the person's own pick keeps the page.
 */
@Composable
internal fun PickerScreen(
    target: PickerTarget,
    onBack: () -> Unit,
    routes: PickerRoutes = PickerRoutes(),
    onDone: (String) -> Unit = {},
    onTask: (String) -> Unit = {},
    viewModel: PickerViewModel = hiltViewModel(),
) {
    val page = remember(viewModel, target) { viewModel.open(target) }
    val host by viewModel.host.collectAsState()
    val ui = page.shown() ?: PickerUi(read = pageReadOf(host), use = target.use, task = target.task)
    val done by rememberUpdatedState(onDone)
    val told by rememberUpdatedState(onTask)
    LaunchedEffect(ui.saved, ui.chosen) { if (ui.isDone) done(ui.chosen) }
    LaunchedEffect(ui.task) { if (ui.task.isNotEmpty()) told(ui.task) }
    PickerFrame(ui, viewModel, onBack, routes, host)
}

/** T4 over its values, with T48 or T47 beside it or over it. */
@Composable
internal fun PickerFrame(
    ui: PickerUi,
    actions: PickerActions,
    onBack: () -> Unit,
    routes: PickerRoutes = PickerRoutes(),
    host: SidecarHostState = SidecarHostState.Online,
) {
    var method by rememberSaveable { mutableStateOf(false) }
    val combination = ui.combination
    val beside = LocalWindowLayout.current.isMediumWidthOrWider
    val closeDetail = { if (method) method = false else actions.closeCombination() }
    val covered = !beside && (method || combination != null)
    if (beside && (method || combination != null)) BackHandler(onBack = closeDetail)
    KitScreen(
        title = when {
            covered && method -> stringResource(R.string.picker_method)
            covered && combination != null -> combination.row.name
            else -> stringResource(R.string.models_title)
        },
        onBack = if (covered) closeDetail else onBack,
        action = routes.settings?.takeUnless { covered }?.let {
            KitAction(stringResource(R.string.settings), icon = Icons.Outlined.Settings, onClick = it)
        },
    ) {
        KitPanes(
            detail = when {
                method -> ({ PickerMethod(ui) })
                combination != null -> ({ PickerCombination(ui, combination, actions, named = beside) { method = true } })
                else -> null
            },
            onCloseDetail = closeDetail,
        ) {
            PickerList(ui, actions, routes, host) { method = true }
        }
    }
    ui.confirm?.let { PickerConfirm(it, ui.task, actions) }
}

@Composable
private fun PickerList(ui: PickerUi, actions: PickerActions, routes: PickerRoutes, host: SidecarHostState, openMethod: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val failed = stringResource(R.string.models_unread)
    val words = pageWords(ui.read, host, empty = stringResource(R.string.bot_run_models_empty), failed = failed)
    val folds = rememberKitFolds(ui.totalCount)
    val recommended = stringResource(R.string.picker_recommended, stringResource(modelTaskWords(ui.task)))
    val sections = modelSections(ui.rows)
    val searches = stringResource(R.string.compute_service_web_search)
    val addKey = stringResource(R.string.provider_keys_add)
    val localNone = stringResource(modelLocalNoneWords(ui.localNoneId))
    val ways = stringResource(R.string.model_none_ways)
    KitColumn {
        val none = ui.noModel
        if (none != null) {
            error(ui, actions)
            noModel(none, ways, ui, actions, routes, locale)
            // what the person switched off themselves is switched on there
            tiersOff(ui.tiersOffCount, routes.tiers)
            return@KitColumn
        }
        val runs = ui.read.shown.body != KitBody.Unavailable
        if (runs) block("tasks") { PickerTasks(ui.task, actions::setTask) }
        error(ui, actions)
        read(ui.read.shown, words, actions::refresh, skeletonRows = 6) {
            if (ui.recommended.isNotEmpty()) {
                title(recommended, "recommended")
                rows(ui.recommended, { "recommended:" + it.key }) { PickerRow(it, ui, actions, routes, locale, why = true) }
                if (ui.baseline.isNotEmpty()) note(ui.baseline, "baseline")
            }
            if (12 < ui.totalCount || ui.query.isNotEmpty()) block("search") { PickerSearch(ui.query, actions::setQuery) }
            models(ui, sections, folds, actions, routes, locale)
            if (ui.localNoneId.isNotEmpty() && ui.query.isEmpty()) note(localNone, "no local model")
            more(ui.more, failed, onMore = actions::loadOlder)
            tiersOff(ui.tiersOffCount, routes.tiers)
            if (ui.canConnectGoogle && routes.google != null) {
                group("google") {
                    KitRow(
                        stringResource(R.string.google_plan_title),
                        end = KitEnd.Act(KitAction(stringResource(R.string.plans_connect), onClick = routes.google)),
                    )
                }
            }
            if (routes.key != null) {
                group("add key") { KitRow(addKey, end = KitEnd.Go(), onClick = { routes.key.invoke("") }) }
            }
            if (ui.searches.isNotEmpty()) {
                title(searches, "searches")
                rows(ui.searches, { "search:" + it.key }) { SearchRow(it, locale) }
            }
        }
        if (runs) group("options") { PickerOptions(ui, actions, openMethod) }
    }
}

private fun KitColumnScope.tiersOff(count: Int, onOpen: (() -> Unit)?) {
    if (count == 0) return
    group("tiers") {
        KitRow(
            pluralStringResource(R.plurals.model_tiers_off_count, count, count),
            end = if (onOpen == null) KitEnd.None else KitEnd.Go(),
            onClick = onOpen,
        )
    }
}

/** In the list's place: why the person has no model, and what gives them one. */
private fun KitColumnScope.noModel(none: NoModelUi, heading: String, ui: PickerUi, actions: PickerActions, routes: PickerRoutes, locale: Locale) {
    block("no model") { KitMessage(stringResource(noModelWords(none.whyId)), inCard = true) }
    val ways = none.ways.filter { it.wayId == Sdk.SidecarNoModelWayDownload || routes.way(it) != null }
    if (ways.isEmpty()) return
    title(heading, "ways")
    group("ways of a model") {
        ways.forEach { way ->
            val row = ui.rows.firstOrNull { it.key == way.model }
            val file = row?.onDevice
            when {
                way.wayId != Sdk.SidecarNoModelWayDownload -> NoModelWayRow(way, onOpen = routes.way(way))
                // under way, or it failed: the row of its file says which
                row != null && file != null && file.state in FILES_AT_WORK -> FileRow(row, file, actions, locale)
                else -> NoModelWayRow(
                    way,
                    act = KitAction(stringResource(if (way.started) R.string.models_pull_resume else R.string.models_pull)) { actions.download(way.model) },
                )
            }
        }
    }
}

private val FILES_AT_WORK = setOf(Sdk.SidecarModelFileDownloading, Sdk.SidecarModelFileRemoving, Sdk.SidecarModelFileFailed)

private fun PickerRoutes.way(way: NoModelWayUi): (() -> Unit)? = when (way.wayId) {
    Sdk.SidecarNoModelWayPlans -> plans
    Sdk.SidecarNoModelWayComputer -> computers
    else -> null
}

/** The groups in the order they come, with what is in each. */
@Composable
private fun modelSections(rows: List<ModelRowUi>): List<KitSection<ModelRowUi>> =
    rows.groupBy { it.group }.map { (group, held) -> KitSection(group, stringResource(modelGroupWords(group)), held) }

private fun KitColumnScope.models(
    ui: PickerUi,
    sections: List<KitSection<ModelRowUi>>,
    folds: KitFolds,
    actions: PickerActions,
    routes: PickerRoutes,
    locale: Locale,
) {
    if (ui.query.isNotEmpty()) {
        // what was searched for is never under a fold
        sections.forEach { section ->
            title(section.title, "found:" + section.key)
            rows(section.items, { it.key }) { PickerRow(it, ui, actions, routes, locale) }
        }
        if (sections.isEmpty()) block("none") { KitMessage(stringResource(R.string.picker_none), inCard = true) }
        return
    }
    sections(sections, folds, key = { it.key }, selected = { it.picked || it.key == ui.combination?.row?.key }) {
        PickerRow(it, ui, actions, routes, locale)
    }
}

@Composable
private fun PickerTasks(task: String, onTask: (String) -> Unit) {
    KitFilters(modelTasks.map { KitOption(it, stringResource(modelTaskWords(it))) }, setOf(task), onTask)
}

@Composable
private fun PickerSearch(query: String, onQuery: (String) -> Unit) {
    // the field is the person's while they type; the controller's answer comes back a moment later
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    KitSearch(
        field,
        onChange = {
            val changed = it.text != field.text
            field = it
            if (changed) onQuery(it.text)
        },
        label = stringResource(R.string.burner_search_title),
    )
}

/** A model: a tap picks it, its tag opens what the tag says, and what keeps it from being picked is said with what helps. */
@Composable
private fun PickerRow(
    row: ModelRowUi,
    ui: PickerUi,
    actions: PickerActions,
    routes: PickerRoutes,
    locale: Locale,
    // the reason it is recommended, said once: not again on its row in the list
    why: Boolean = false,
) {
    val session = row.session
    if (session != null) {
        SessionRow(row, session, routes)
        return
    }
    Column {
        val fix = modelFix(row, routes)
        KitRow(
            title = row.name,
            supporting = modelLines(
                row.fullNames,
                modelWhyWords(row.whyId).takeIf { why && it != 0 }?.let { stringResource(it) },
                kitFacts(
                    modelPriceWords(row, locale),
                    // the pill says who can read it; a core that has none still says it in its own words
                    if (row.local || row.tierId.isNotEmpty()) null else row.privacy,
                    row.holder,
                    if (row.anySeller) stringResource(R.string.models_any_seller) else null,
                    if (row.labelSigned) null else stringResource(R.string.models_unsigned),
                ),
                row.reason.ifEmpty { null },
            ),
            titleLines = KIT_WHOLE,
            pill = tierPill(row.tierId),
            selected = row.picked,
            enabled = row.canPick || fix != null,
            end = when {
                fix != null -> KitEnd.Act(fix)
                row.canPick -> KitEnd.Act(
                    KitAction(modelTagWords(row.tag)) {
                        if (row.tag.detail.isEmpty()) actions.openCombination(row.key) else actions.toggleDetail(row.key)
                    },
                )
                else -> KitEnd.None
            },
            onClick = if (row.canPick) ({ actions.pick(row) }) else null,
            leading = if (row.picked) ({ KitRowIcon(Icons.Filled.Check, BlueMedium) }) else null,
        )
        if (row.tagOpen && row.tag.detail.isNotEmpty()) {
            KitRow(row.tag.detail, end = KitEnd.Go(), onClick = { actions.openCombination(row.key) })
        }
        row.onDevice?.let { if (it.state != Sdk.SidecarModelFileWhole) FileRow(row, it, actions, locale) }
    }
}

/** What helps with a row that can't be picked, null for nothing here. */
@Composable
private fun modelFix(row: ModelRowUi, routes: PickerRoutes): KitAction? {
    val (words, open) = when (row.fix) {
        Sdk.SidecarModelFixProviders -> R.string.overrun_title to routes.providers
        Sdk.SidecarModelFixPlans -> R.string.plans_connect to routes.plans
        Sdk.SidecarModelFixGoogle -> R.string.plans_connect to routes.google
        // its page says what the key needs
        Sdk.SidecarModelFixKey -> R.string.migration_bar_open to routes.key?.let { open -> { open(row.provider) } }
        else -> return null
    }
    return open?.let { KitAction(stringResource(words), onClick = it) }
}

/** The file of a model of this device: what it takes, how far its download is, and the one thing to do about it. */
@Composable
internal fun FileRow(row: ModelRowUi, file: ModelFileUi, actions: PickerActions, locale: Locale) {
    val facts = modelFileWords(file, locale)
    when (file.state) {
        Sdk.SidecarModelFileDownloading -> KitRow(
            title = if (file.percent < 0) {
                stringResource(R.string.models_downloading)
            } else {
                stringResource(R.string.models_downloading_percent, file.percent)
            },
            supporting = facts,
            end = KitEnd.Busy(stringResource(R.string.models_downloading)),
        )
        Sdk.SidecarModelFileRemoving -> KitRow(facts ?: row.name, end = KitEnd.Busy(stringResource(R.string.remove)))
        else -> KitRow(
            title = facts ?: row.name,
            supporting = when (file.state) {
                Sdk.SidecarModelFileFailed -> stringResource(modelFileErrorWords(file.errorId))
                Sdk.SidecarModelFilePart -> stringResource(R.string.models_part)
                else -> null
            },
            end = KitEnd.Act(
                KitAction(
                    stringResource(if (file.state == Sdk.SidecarModelFilePart) R.string.models_pull_resume else R.string.models_pull),
                ) { actions.download(row.key) },
            ),
        )
    }
}

/** A harness left open, whose task has a review of its own; one that can't take a task says why. */
@Composable
private fun SessionRow(row: ModelRowUi, session: ModelSessionUi, routes: PickerRoutes) {
    val open = routes.session?.takeIf { session.offerId.isNotEmpty() }
    KitRow(
        title = row.name,
        supporting = kitFacts(
            if (session.state == Sdk.SidecarModelSessionTeamNotAllowed) {
                stringResource(modelSessionWords(session.state), session.harness)
            } else {
                stringResource(modelSessionWords(session.state))
            },
            session.harness,
            session.device,
            session.effort,
            session.permission,
            session.path,
            stringResource(R.string.models_unsigned),
        ),
        pill = tierPill(row.tierId),
        enabled = open != null,
        end = if (open == null) KitEnd.None else KitEnd.Go(),
        onClick = open?.let { { it(session.offerId) } },
    )
}

@Composable
private fun SearchRow(search: ModelSearchUi, locale: Locale) {
    val nanoUsd = remember(search.usdPerSearch) {
        search.usdPerSearch.toBigDecimalOrNull()?.multiply(BigDecimal.TEN.pow(9))?.toBigInteger()?.toLong()
    }
    KitRow(
        title = search.providerName,
        pill = tierPill(search.tierId),
        supporting = search.disclosure.ifEmpty { null },
        end = if (nanoUsd == null) KitEnd.None else KitEnd.Value(kitMoney(nanoUsd, KitMoney.Exact, locale)),
    )
}

/** What the list holds, and the way to how its tags are made. */
@Composable
private fun PickerOptions(ui: PickerUi, actions: PickerActions, openMethod: () -> Unit) {
    if (ui.showAll || ui.hiddenCount != 0) {
        KitRow(
            stringResource(R.string.bot_agents_show_all),
            supporting = if (ui.showAll) null else pluralStringResource(R.plurals.picker_hidden, ui.hiddenCount, ui.hiddenCount),
            end = KitEnd.Switch(ui.showAll, actions::setShowAll),
        )
    }
    KitRow(stringResource(R.string.picker_method), end = KitEnd.Go(), onClick = openMethod)
}

/** What a pick's companies are told, before the pick is saved. */
@Composable
private fun PickerConfirm(review: ModelReviewUi, task: String, actions: PickerActions) {
    KitConfirm(
        title = review.name,
        body = kitFacts(review.price, if (review.tierId.isEmpty()) review.privacy else null).orEmpty(),
        confirm = KitAction(stringResource(R.string.picker_use_for, stringResource(modelTaskWords(task)))) {
            actions.confirmPick(review.revision)
        },
        onDismiss = actions::cancelPick,
        extra = {
            tierPill(review.tierId)?.let { KitPillLine(null, it) }
            review.members.forEach { KitNote(modelMemberWords(it)) }
            if (review.changed) KitMessage(stringResource(R.string.models_changed))
        },
    )
}

/** Why the last act wasn't done, until the person has read it. */
private fun KitColumnScope.error(ui: PickerUi, actions: PickerActions) {
    if (ui.rulesUnreadable) block("unreadable") { KitMessage(stringResource(R.string.models_unreadable), inCard = true) }
    if (ui.errorId.isEmpty()) return
    block("error") {
        KitMessage(
            stringResource(modelErrorWords(ui.errorAct, ui.errorId)),
            action = KitAction(stringResource(R.string.got_it), onClick = actions::clearError),
            inCard = true,
        )
    }
}
