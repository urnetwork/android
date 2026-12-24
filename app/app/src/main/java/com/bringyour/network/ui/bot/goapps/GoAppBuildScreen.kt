package com.bringyour.network.ui.bot.goapps

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.programs.bytes
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFact
import com.bringyour.network.ui.kit.KitFacts
import com.bringyour.network.ui.kit.KitFilters
import com.bringyour.network.ui.kit.KitFolds
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitSection
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.rememberKitFolds
import com.bringyour.sdk.Sdk

/** T73 in its frame, drawn from state alone: the source, what its build does or found, and the file that was built last. */
@Composable
internal fun GoAppBuildFrame(ui: GoAppUi?, host: SidecarHostState, actions: GoAppActions, links: GoAppLinks, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val none = stringResource(R.string.go_app_not_found)
    val words = goAppReadWords(read, host, empty = none, failed = stringResource(R.string.go_apps_failed), unavailable = none)
    val text = goAppBuildText(ui)
    val problem = ui?.let { goAppProblem(it) }
    val folds = rememberKitFolds((ui?.faults?.count ?: 0).toInt())
    var adding by rememberSaveable { mutableStateOf(false) }
    KitScreen(
        title = ui?.name?.takeIf { it.isNotEmpty() }?.let { untrusted(it) } ?: stringResource(R.string.go_app_build),
        onBack = onBack,
        overflow = listOfNotNull(
            // built, and only to run: the same source can still be built once more
            if (ui?.canBuild == true && ui.buildPrimaryId == Sdk.SidecarGoAppDoRun) {
                KitAction(stringResource(R.string.go_app_build_again), onClick = actions::build)
            } else {
                null
            },
        ),
        foot = if (ui == null) null else buildFoot(ui, actions),
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {
                if (ui == null) return@read
                problem(problem)
                building(ui, text)
                faults(ui, text, folds, actions, links) { adding = true }
                file(ui, text, actions)
                files(ui, text, links)
            }
        }
    }
    if (ui == null) return
    GoAppSheets(ui, actions, links)
    val missing = ui.build.missingImports
    if (adding && missing.isNotEmpty()) {
        val add = stringResource(R.string.go_app_add_module)
        val names = missing.map { pageAddress(it) }
        KitConfirm(
            title = add,
            // the core adds one for each of them, whichever row was pressed
            body = if (names.size == 1) stringResource(R.string.go_app_add_module_body, names[0]) else stringResource(R.string.go_app_add_modules_body, names.joinToString(", ")),
            confirm = KitAction(add, enabled = ui.canBuild) {
                adding = false
                actions.addModules()
            },
            onDismiss = { adding = false },
        )
    }
}

/** The titles of the page's cards, read before its column is laid out. */
private class GoAppBuildText(
    val toolsFirst: String?,
    val errors: String,
    val noFile: String,
    val noneFound: String,
    val modulesMissing: String,
    val failed: String,
    val fileKept: String,
    val lastBuild: String,
    val sourceMoved: String,
    val olderGo: String,
    val files: String,
    val noSource: String,
    val more: String?,
    val readFailed: String,
)

@Composable
private fun goAppBuildText(ui: GoAppUi?): GoAppBuildText {
    val tools = ui?.build?.toolsByteCount ?: 0
    val more = ((ui?.sourceCount ?: 0) - (ui?.sources?.size ?: 0)).toInt()
    return GoAppBuildText(
        toolsFirst = if (tools == 0L) null else stringResource(R.string.go_app_tools_first, bytes(tools)),
        errors = stringResource(R.string.bot_sessions_group_count, stringResource(R.string.go_app_errors), (ui?.faults?.count ?: 0).toInt()),
        noFile = stringResource(R.string.go_app_errors_no_file),
        noneFound = stringResource(R.string.go_app_errors_none_found, ui?.faults?.search.orEmpty()),
        modulesMissing = stringResource(R.string.go_app_modules_missing),
        failed = stringResource(R.string.go_app_build_failed),
        fileKept = stringResource(R.string.go_app_file_kept),
        lastBuild = stringResource(R.string.go_app_last_build),
        sourceMoved = stringResource(R.string.go_app_source_moved),
        olderGo = stringResource(R.string.go_app_older_go),
        files = stringResource(R.string.bot_thr_files),
        noSource = stringResource(R.string.go_app_no_source),
        more = if (more <= 0) null else pluralStringResource(R.plurals.go_app_more_files, more, more),
        readFailed = stringResource(R.string.go_apps_failed),
    )
}

/** Cancel while it builds, then the one thing that comes next: Build, or Run. */
@Composable
private fun buildFoot(ui: GoAppUi, actions: GoAppActions): (@Composable ColumnScope.() -> Unit)? = when {
    ui.build.phaseId.isNotEmpty() -> ({
        KitButton(
            KitAction(stringResource(R.string.cancel), enabled = ui.canCancelBuild, onClick = actions::cancelBuild),
            KitWeight.Secondary,
            fill = true,
            busy = ui.makingId == Sdk.SidecarGoAppDoCancelBuild,
        )
    })
    ui.buildPrimaryId == Sdk.SidecarGoAppDoRun -> ({ GoAppRunButton(ui, actions) })
    ui.buildPrimaryId == Sdk.SidecarGoAppDoBuild -> ({ GoAppBuildButton(ui, actions) })
    else -> null
}

// what it does now, or for want of what the last one ended
private fun KitColumnScope.building(ui: GoAppUi, text: GoAppBuildText) {
    val build = ui.build
    if (build.phaseId.isNotEmpty()) {
        group("building") { GoAppBuildLine(build) }
        return
    }
    text.toolsFirst?.let { note(it, key = "tools") }
    if (build.missingModules.isNotEmpty()) {
        note(text.modulesMissing, key = "modules", tone = KitTone.Danger)
        rows(build.missingModules, key = { "module:$it" }) { KitRow(title = pageAddress(it), titleLines = 2) }
    } else if (build.errorText.isNotEmpty()) {
        note(text.failed, key = "failed", tone = KitTone.Danger)
        note(untrusted(build.errorText), key = "failed-why")
    }
}

// the errors of the source, by file where there are many: each opens its line
private fun KitColumnScope.faults(ui: GoAppUi, text: GoAppBuildText, folds: KitFolds, actions: GoAppActions, links: GoAppLinks, onAdd: () -> Unit) {
    val faults = ui.faults
    // while the next build runs, nothing is known to be wrong
    if (faults.count == 0L || ui.build.phaseId.isNotEmpty()) return
    title(text.errors, key = "errors")
    if (faults.canSearch) {
        block("errors-search") { FaultSearch(faults, actions) }
        block("errors-files") { FaultFiles(faults, text.noFile, actions) }
    }
    if (faults.found == 0L) note(text.noneFound, key = "errors-none")
    val row: @Composable (GoAppFault) -> Unit = { FaultRow(it, ui.canBuild, links, onAdd) }
    if (faults.groups.isEmpty()) {
        rows(faults.rows.rows, key = { "error:" + it.key }, row = row)
    } else {
        val byFile = faults.rows.rows.groupBy { it.group }
        sections(
            byFile.map { (path, found) -> KitSection("errors:$path", untrusted(path).ifEmpty { text.noFile }, found, urgent = path == byFile.keys.first()) },
            folds,
            key = { "error:" + it.key },
            row = row,
        )
    }
    more(faults.rows.older, failed = text.readFailed, key = "errors-more", onMore = actions::moreFaults)
    if (ui.file != null) note(text.fileKept, key = "file-kept")
}

@Composable
private fun FaultSearch(faults: GoAppFaults, actions: GoAppActions) {
    var typed by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(faults.search)) }
    KitSearch(typed, { typed = it; actions.findFaults(it.text, faults.path, faults.filtered) }, stringResource(R.string.go_app_errors_search))
}

// the files with errors, one at a time, with how many each has
@Composable
private fun FaultFiles(faults: GoAppFaults, noFile: String, actions: GoAppActions) {
    KitFilters(
        options = faults.groups.map { KitOption(it.path, untrusted(it.path).ifEmpty { noFile } + " " + kitCount(it.count)) },
        selected = if (faults.filtered) setOf(faults.path) else emptySet(),
        onToggle = { path -> actions.findFaults(faults.search, path, filtered = !(faults.filtered && faults.path == path)) },
    )
}

/** "main.go:14" and what is wrong there, read as one. */
@Composable
private fun FaultRow(fault: GoAppFault, canAdd: Boolean, links: GoAppLinks, onAdd: () -> Unit) {
    val place = if (fault.path.isEmpty()) "" else pageAddress(if (fault.line == 0L) fault.path else fault.path + ":" + fault.line)
    val opens: (() -> Unit)? = if (fault.address.isEmpty()) null else ({ links.edit(fault.address, fault.line.toInt()) })
    KitRow(
        title = place.ifEmpty { untrusted(fault.message) },
        titleLines = 2,
        supporting = if (place.isEmpty()) null else untrusted(fault.message),
        end = when {
            fault.missingImport.isNotEmpty() -> KitEnd.Act(KitAction(stringResource(R.string.go_app_add_module), enabled = canAdd, onClick = onAdd))
            opens != null -> KitEnd.Go()
            else -> KitEnd.None
        },
        onClick = opens,
    )
}

// the file that was built last, which stays when a later build fails
private fun KitColumnScope.file(ui: GoAppUi, text: GoAppBuildText, actions: GoAppActions) {
    val file = ui.file ?: return
    title(text.lastBuild, key = "file")
    group("file-facts") {
        KitFacts(
            listOf(
                KitFact(stringResource(R.string.programs_size), bytes(file.byteCount)),
                KitFact(stringResource(R.string.go_app_go_version), untrusted(file.goVersion)),
                KitFact(stringResource(R.string.go_app_built_at), pageTime(file.builtAtMillis)),
            ),
        )
    }
    if (file.sourceMoved) note(text.sourceMoved, key = "source-moved")
    if (file.hasHole) {
        block("hole") {
            KitAttention(
                stringResource(R.string.go_app_hole),
                actions = listOf(KitAction(stringResource(R.string.go_app_rebuild), enabled = ui.canBuild, onClick = actions::build)),
            )
        }
    } else if (file.isOlderGo) {
        note(text.olderGo, key = "older-go")
    }
}

// every file of the source opens in the editor
private fun KitColumnScope.files(ui: GoAppUi, text: GoAppBuildText, links: GoAppLinks) {
    title(text.files, key = "files")
    if (ui.folder.isNotEmpty()) note(pageAddress(ui.folder), key = "folder")
    if (ui.noSource) block("no-source") { KitMessage(text.noSource) }
    rows(ui.sources, key = { "file:" + it.path }) { source ->
        val opens: (() -> Unit)? = if (source.address.isEmpty()) null else ({ links.edit(source.address, 0) })
        KitRow(title = pageAddress(source.path), titleLines = 2, end = if (opens == null) KitEnd.Value(bytes(source.byteCount)) else KitEnd.Go(bytes(source.byteCount)), onClick = opens)
    }
    text.more?.let { note(it, key = "more-files") }
}
