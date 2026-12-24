package com.bringyour.network.ui.bot.goapps

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFolds
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSection
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.rememberKitFolds
import com.bringyour.sdk.Sdk

/** What the list of Go apps asks its controller for, and the page a row opens. */
internal interface GoAppsActions {
    fun refresh() = Unit
    fun older() = Unit
    fun search(text: String) = Unit
    fun open(key: String) = Unit
    fun make(name: String) = Unit
    fun dismissMake() = Unit
}

/** The group's words, how it folds and what is looked for in it, read before the page's column is laid out. */
internal class GoAppsText(
    val title: String,
    val none: String,
    val groups: Map<String, String>,
    val words: KitReadWords,
    val folds: KitFolds,
)

@Composable
internal fun goAppsText(ui: GoAppsUi?, host: SidecarHostState): GoAppsText {
    val failed = stringResource(R.string.go_apps_failed)
    return GoAppsText(
        title = stringResource(R.string.go_apps_title),
        none = stringResource(R.string.go_apps_none_found, ui?.search.orEmpty()),
        groups = mapOf(
            Sdk.SidecarGoAppGroupNeedsYou to stringResource(R.string.programs_group_needs_you),
            Sdk.SidecarGoAppGroupRunning to stringResource(R.string.go_app_state_running),
            Sdk.SidecarGoAppGroupNotRunning to stringResource(R.string.programs_group_not_running),
        ),
        words = goAppReadWords(ui?.read ?: pageReadOf(host), host, empty = failed, failed = failed, unavailable = failed),
        folds = rememberKitFolds((ui?.count ?: 0).toInt()),
    )
}

/** Whether there is anything to say of Go apps: a person who has none, or whose core can't have any, sees no heading for them. */
internal val GoAppsUi?.shows: Boolean
    get() = when (this?.read?.shown?.body) {
        KitBody.Content, KitBody.Failed -> true
        else -> false
    }

/**
 * The second group of the Programs page (T13, owner decision 1201): the
 * person's Go apps under their own heading. A Go app has no agents, so
 * nothing of a program's row is on its row.
 */
internal fun KitColumnScope.goApps(ui: GoAppsUi?, text: GoAppsText, actions: GoAppsActions, selected: String?, titled: Boolean = true) {
    if (ui == null || !ui.shows) return
    if (titled) title(text.title, key = "go-apps")
    if (ui.canSearch) block("go-apps-search") { GoAppsSearch(ui, actions) }
    read(ui.read.shown, text.words, onRetry = actions::refresh, key = "go-apps-read", inCard = true) {
        if (ui.found == 0L && 0L < ui.count) note(text.none, key = "go-apps-none")
        val row: @Composable (GoAppItem) -> Unit = { GoAppRow(it, it.key == selected) { actions.open(it.key) } }
        if (ui.groups.isEmpty()) {
            rows(ui.rows.rows, key = { "go-app:" + it.key }, row = row)
        } else {
            val byGroup = ui.rows.rows.groupBy { it.group }
            sections(
                ui.groups.map { KitSection("go-apps:" + it.id, text.groups[it.id].orEmpty(), byGroup[it.id].orEmpty(), it.urgent) },
                text.folds,
                key = { "go-app:" + it.key },
                selected = { it.key == selected },
                row = row,
            )
        }
        more(ui.rows.older, failed = text.words.failed, key = "go-apps-more", onMore = actions::older)
    }
}

@Composable
private fun GoAppsSearch(ui: GoAppsUi, actions: GoAppsActions) {
    var typed by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(ui.search)) }
    KitSearch(typed, { typed = it; actions.search(it.text) }, stringResource(R.string.go_apps_search))
}

/** Its name, where it runs and what it does now. */
@Composable
private fun GoAppRow(app: GoAppItem, selected: Boolean, onOpen: () -> Unit) {
    val here = stringResource(R.string.manage_devices_this_device)
    val devices = listOfNotNull(here.takeIf { app.onThisDevice }) + app.deviceNames
    KitRow(
        title = untrusted(app.name),
        supporting = kitFacts(
            if (devices.isEmpty()) null else goAppNames(devices),
            if (app.host.isEmpty()) null else pageAddress(app.host),
            // the others are on its page
            if (app.moreHostCount == 0L) null else "+" + kitCount(app.moreHostCount),
            if (app.building) stringResource(R.string.go_app_building) else null,
            goAppSeen(app.seenAtMillis),
            if (app.agentName.isEmpty()) null else stringResource(R.string.go_app_built_by, untrusted(app.agentName)),
            if (app.hasHole) stringResource(R.string.go_app_hole) else null,
        ),
        end = when {
            app.stateId == Sdk.SidecarGoAppStateWaiting -> KitEnd.Chip(goAppState(app.stateId), KitTone.Caution)
            app.idle -> KitEnd.Chip(stringResource(R.string.go_app_still_needed), KitTone.Caution)
            else -> KitEnd.Status(goAppDot(app.stateId, away = app.seenAtMillis != 0L), goAppState(app.stateId))
        },
        selected = selected,
        onClick = onOpen,
    )
}

/** Go apps alone, for a person whose programs fill the page above them (more than a hundred). */
@Composable
internal fun GoAppsFrame(ui: GoAppsUi?, host: SidecarHostState, actions: GoAppsActions, onBack: () -> Unit) {
    val text = goAppsText(ui, host)
    KitScreen(title = text.title, onBack = onBack) {
        KitColumn {
            if (ui.shows) {
                goApps(ui, text, actions, selected = null, titled = false)
            } else {
                read((ui?.read ?: pageReadOf(host)).shown, text.words, onRetry = actions::refresh, skeletonRows = 5) {}
            }
        }
    }
}
