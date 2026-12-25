package com.bringyour.network.ui.bot.models

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFilters
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.sdk.Sdk

/** T62: a rule chosen here is a draft until Save. The team's own rule holds beside it and is read alone. */
@Composable
internal fun ModelPlaces(ui: ModelSettingsUi, residency: ModelResidencyUi, actions: ModelSettingsActions, onDone: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val team = ui.teamResidency
    val teamTitle = stringResource(R.string.models_team_rule)
    val means = stringResource(R.string.models_residency_line)
    val noHolder = stringResource(R.string.models_residency_off_holder, ui.unnamedHolders.joinToString(", "))
    val noTee = stringResource(R.string.models_residency_off_tee, ui.noTeeProviders.joinToString(", "))
    val rules = listOf(
        Sdk.SidecarModelResidencyAnywhere, Sdk.SidecarModelResidencyCustodian, Sdk.SidecarModelResidencyAllow, Sdk.SidecarModelResidencyDeny,
    )
    val placed = residency.rule == Sdk.SidecarModelResidencyAllow || residency.rule == Sdk.SidecarModelResidencyDeny
    var search by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val all = if (placed) ui.places else emptyList()
    val shown = remember(all, search.text, locale) { modelPlaces(all, search.text, locale) }
    // the likely ones first, then every place
    val near = remember(all, locale) { listOf(Sdk.SidecarModelPlaceEurope, "US", locale.country).distinct().filter { it in all } }
    KitColumn {
        modelSettingsError(ui, actions)
        if (team != null) {
            title(teamTitle, "team")
            group("team:rule") { KitRow(modelResidencyWords(team, locale), enabled = false) }
        }
        rows(rules, { "rule:$it" }) { rule ->
            KitRow(
                stringResource(modelResidencyRuleWords(rule)),
                enabled = ui.canChange,
                end = KitEnd.Choice(rule == residency.rule),
                onClick = { actions.setResidencyRule(rule) },
            )
        }
        if (residency.rule != Sdk.SidecarModelResidencyAnywhere) {
            if (ui.unnamedHolders.isNotEmpty()) note(noHolder, "holders")
            if (ui.noTeeProviders.isNotEmpty()) note(noTee, "tee")
        }
        note(means, "means")
        // Save stays above the long list, where the thumb finds it
        block("save") {
            Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                KitButton(
                    KitAction(stringResource(R.string.save), enabled = ui.canSaveResidency) {
                        actions.saveResidency()
                        onDone()
                    },
                    KitWeight.Primary,
                    fill = true,
                )
            }
        }
        if (!placed) return@KitColumn
        if (near.isNotEmpty() && search.text.isEmpty()) {
            block("near") {
                KitFilters(
                    near.map { KitOption(it, modelPlaceName(it, locale)) },
                    residency.places.toSet(),
                    { actions.setResidencyPlace(it, it !in residency.places) },
                )
            }
        }
        block("search") { KitSearch(search, onChange = { search = it }, label = stringResource(R.string.country)) }
        rows(shown, { "place:" + it.first }) { (place, name) ->
            KitRow(
                name,
                enabled = ui.canChange,
                selected = place in residency.places,
                end = KitEnd.Choice(place in residency.places),
                onClick = { actions.setResidencyPlace(place, place !in residency.places) },
            )
        }
    }
}

/** The models that may run, all or those checked. */
@Composable
internal fun ModelAllowed(ui: ModelSettingsUi, page: ModelAllowUi, actions: ModelSettingsActions, host: SidecarHostState) {
    val failed = stringResource(R.string.models_unread)
    val line = stringResource(R.string.models_allow_line)
    var search by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(page.query)) }
    KitColumn {
        modelSettingsError(ui, actions)
        note(line, "line")
        block("save") {
            Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                if (page.nameMaxCount < page.nameCount) {
                    KitMessage(pluralStringResource(R.plurals.models_allow_too_many, page.nameCount, page.nameCount, page.nameMaxCount), inCard = true)
                }
                KitButtonPair(
                    secondary = {
                        KitButton(
                            KitAction(stringResource(R.string.models_allow_every_action), enabled = !page.saving, onClick = actions::allowEvery),
                            KitWeight.Secondary, fill = true,
                        )
                    },
                    primary = {
                        KitButton(
                            KitAction(stringResource(R.string.save), enabled = page.canSave, onClick = actions::saveAllowed),
                            KitWeight.Primary, fill = true, busy = page.saving,
                        )
                    },
                )
            }
        }
        if (12 < page.totalCount || page.query.isNotEmpty()) {
            block("search") {
                KitSearch(
                    search,
                    onChange = {
                        val changed = it.text != search.text
                        search = it
                        if (changed) actions.setAllowedQuery(it.text)
                    },
                    label = stringResource(R.string.burner_search_title),
                )
            }
        }
        rows(page.rows, { it.key }) { row ->
            KitRow(
                row.name,
                pill = tierPill(row.tierId),
                supporting = modelLines(
                    row.fullNames,
                    kitFacts(row.providerName, if (row.local) stringResource(R.string.picker_free) else row.label.takeIf { row.tierId.isEmpty() }),
                ),
                titleLines = KIT_WHOLE,
                enabled = !page.saving,
                selected = row.allowed,
                end = KitEnd.Choice(row.allowed),
                onClick = { actions.setAllowed(row.key, !row.allowed) },
            )
        }
        if (page.rows.isEmpty()) block("none") { KitNote(stringResource(R.string.picker_none)) }
        more(page.more, failed, onMore = actions::loadMoreAllowed)
    }
}

/** T24: for every company or one, how its calls leave now and the ways there are under what each lets the company see, a refused one with why. */
@Composable
internal fun ModelExitsPage(
    ui: ModelSettingsUi,
    page: ModelExitsUi,
    actions: ModelSettingsActions,
    host: SidecarHostState,
    // whether another company can be picked: not on the page of one key
    companies: Boolean = true,
) {
    val locale = LocalConfiguration.current.locales[0]
    val now = page.now
    val every = stringResource(R.string.models_exits_all)
    val words = pageWords(
        page.read, host, empty = stringResource(R.string.models_exits_refused_policy), failed = stringResource(R.string.models_unread),
    )
    val tee = stringResource(R.string.models_exits_tee)
    // what the company sees is said once over the ways it is true of, and is read before they are chosen from
    val ways = remember(page.rows) { page.rows.groupBy { modelExitSeesWords(it.kind) } }
    val sees = ways.keys.associateWith { if (it == 0) "" else stringResource(it) }
    KitColumn {
        modelSettingsError(ui, actions)
        if (companies && 1 < ui.exits.size) {
            block("companies") {
                KitFilters(
                    ui.exits.map { KitOption(it.provider, it.providerName.ifEmpty { every }) },
                    setOf(now?.provider.orEmpty()),
                    { actions.openExits(it) },
                )
            }
        }
        if (now?.tee == true) note(tee, "tee")
        read(page.read.shown, words, actions::refresh) {
            ways.forEach { (line, group) ->
                val heading = sees[line].orEmpty()
                if (heading.isNotEmpty()) title(heading, "sees:$line")
                rows(group, { it.key }) { row ->
                    KitRow(
                        title = modelExitWords(row.kind, row.target, locale),
                        supporting = kitFacts(
                            if (row.chosen && now?.own == false) stringResource(R.string.models_exits_not_chosen) else null,
                            modelExitRefusalWords(row, locale),
                        ),
                        selected = row.chosen,
                        enabled = row.canChoose || row.chosen,
                        end = KitEnd.Choice(row.chosen),
                        onClick = if (row.canChoose) ({ actions.chooseExit(row.key) }) else null,
                    )
                }
            }
        }
    }
}
