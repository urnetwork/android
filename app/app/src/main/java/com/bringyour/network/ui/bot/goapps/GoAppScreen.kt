package com.bringyour.network.ui.bot.goapps

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitProgressLines
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.kitProgress
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.sdk.Sdk

/** What the pages of one Go app ask their controller for. An answer names the digest of what was shown. */
internal interface GoAppActions {
    fun refresh() = Unit
    fun build() = Unit
    fun addModules() = Unit

    // the answer to the compiler's download names the size that was shown
    fun allowTools(byteCount: Long) = Unit
    fun dismissTools() = Unit
    fun cancelBuild() = Unit
    fun run() = Unit
    fun keepPermission(key: String, kept: Boolean) = Unit
    fun openChange(path: String, open: Boolean) = Unit
    fun confirmRun(digest: String) = Unit
    fun cancelRun() = Unit
    fun setPublish(question: GoAppQuestion, audienceId: String, durationMillis: Long) = Unit
    fun answer(question: GoAppQuestion, accessId: String) = Unit
    fun publish(question: GoAppQuestion) = Unit

    // "" for every device it runs on
    fun stop(deviceId: String) = Unit
    fun keepRunning(deviceId: String) = Unit
    fun withdraw(key: String) = Unit
    fun dayBudget(usd: String) = Unit
    fun openPlaces(open: Boolean) = Unit
    fun pickPlace(deviceId: String) = Unit
    fun runOn(deviceId: String, digest: String) = Unit
    fun findFaults(search: String, path: String, filtered: Boolean) = Unit
    fun moreFaults() = Unit
}

/** Where the pages of one Go app lead. */
internal interface GoAppLinks {
    // its files and its build (T73)
    fun source() = Unit

    // a file in the editor (T44), at a line from 1, or 0 for none
    fun edit(address: String, line: Int) = Unit
    fun log() = Unit

    // where the request of a publish is approved
    fun approvals() = Unit
    fun moveStorage() = Unit
    fun web(url: String) = Unit
}

/** T76 in its frame, drawn from state alone: what a Go app does, and all that the person decides about it. */
@Composable
internal fun GoAppFrame(
    ui: GoAppUi?,
    // null until its page is read
    log: GoAppLogUi?,
    host: SidecarHostState,
    actions: GoAppActions,
    links: GoAppLinks,
    onBack: () -> Unit,
) {
    val read = ui?.read ?: pageReadOf(host)
    val failed = stringResource(R.string.go_apps_failed)
    val none = stringResource(R.string.go_app_not_found)
    val words = goAppReadWords(read, host, empty = none, failed = failed, unavailable = none)
    val text = goAppText()
    val problem = ui?.let { goAppProblem(it) }
    val cannotBuild = ui?.let { goAppCannotBuild(it.build) }
    val logAsOf = goAppLogAsOf(log, ui?.logDeviceName.orEmpty())
    var withdrawing by remember { mutableStateOf<GoAppPermission?>(null) }
    var budgeting by rememberSaveable { mutableStateOf(false) }
    // the question, by its key, whose sheet is open
    var publishing by rememberSaveable { mutableStateOf("") }
    KitScreen(
        title = ui?.name?.takeIf { it.isNotEmpty() }?.let { untrusted(it) } ?: text.title,
        onBack = onBack,
        // the first build is the page's button, and what it does and finds shows at Source
        overflow = if (ui?.canBuild == true && ui.file != null && ui.primaryId != Sdk.SidecarGoAppDoBuild) {
            listOf(KitAction(stringResource(R.string.go_app_build_again), onClick = actions::build))
        } else {
            emptyList()
        },
        foot = if (ui == null) null else goAppFoot(ui, actions),
    ) {
        KitColumn {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {
                if (ui == null) return@read
                problem(problem)
                asks(ui, actions, links, onPublish = { publishing = it.key })
                now(ui, actions)
                if (cannotBuild != null) note(cannotBuild, key = "cannot-build")
                addresses(ui, links)
                if (ui.file?.hasHole == true) block("hole") { GoAppHoleCard(ui, actions) }
                log(ui, log, logAsOf, text, links)
                may(ui, text, onWithdraw = { withdrawing = it }, onBudget = { budgeting = true })
                source(ui, links)
                did(ui, text)
            }
        }
    }
    if (ui == null) return
    GoAppSheets(ui, actions, links)
    ui.questions.firstOrNull { it.key == publishing && it.publish && it.approvalId.isEmpty() }?.let { question ->
        PublishSheet(ui, question, actions) { publishing = "" }
    }
    if (budgeting) BudgetSheet(ui, actions) { budgeting = false }
    withdrawing?.let { permission ->
        val name = untrusted(ui.name)
        KitConfirm(
            title = stringResource(R.string.go_app_withdraw_title),
            body = listOfNotNull(
                goAppPermission(permission).let { (thing, allows) -> kitFacts(thing, allows) },
                stringResource(if (ui.withdrawStops) R.string.go_app_withdraw_stops else R.string.go_app_withdraw_body, name),
            ).joinToString("\n\n"),
            confirm = KitAction(stringResource(R.string.attached_withdraw), danger = true, enabled = ui.makingId.isEmpty()) {
                withdrawing = null
                actions.withdraw(permission.key)
            },
            onDismiss = { withdrawing = null },
        )
    }
}

/** The titles of the page's cards, read before its column is laid out. */
private class GoAppText(
    val title: String,
    val log: String,
    val may: String,
    val nothing: String,
    val did: String,
    val all: String,
)

@Composable
private fun goAppText() = GoAppText(
    title = stringResource(R.string.go_apps_title),
    log = stringResource(R.string.go_app_log),
    may = stringResource(R.string.go_app_may),
    nothing = stringResource(R.string.go_app_nothing_allowed),
    did = stringResource(R.string.go_app_did),
    all = stringResource(R.string.bot_agents_show_all),
)

/** The page's one button. Stop asks nothing first: it works at once, on every device that runs it. */
@Composable
private fun goAppFoot(ui: GoAppUi, actions: GoAppActions): (@Composable ColumnScope.() -> Unit)? = when (ui.primaryId) {
    Sdk.SidecarGoAppDoStop -> ({
        KitButton(
            KitAction(stringResource(R.string.bot_run_stop), danger = true, enabled = ui.canStop) { actions.stop("") },
            KitWeight.Secondary,
            fill = true,
            busy = ui.stopping,
        )
    })
    Sdk.SidecarGoAppDoRun -> ({ GoAppRunButton(ui, actions) })
    Sdk.SidecarGoAppDoBuild -> ({ GoAppBuildButton(ui, actions) })
    else -> null
}

@Composable
internal fun GoAppRunButton(ui: GoAppUi, actions: GoAppActions) {
    KitButton(
        KitAction(stringResource(R.string.programs_run), enabled = ui.canRun, onClick = actions::run),
        KitWeight.Primary,
        fill = true,
        busy = ui.makingId == Sdk.SidecarGoAppDoRun,
    )
}

@Composable
internal fun GoAppBuildButton(ui: GoAppUi, actions: GoAppActions) {
    val file = ui.file
    val label = when {
        file == null -> R.string.go_app_build
        // nothing of the source changed: only its Go is older than this app's
        !file.sourceMoved && (file.hasHole || file.isOlderGo) -> R.string.go_app_rebuild
        else -> R.string.go_app_build_again
    }
    KitButton(
        KitAction(stringResource(label), enabled = ui.canBuild, onClick = actions::build),
        KitWeight.Primary,
        fill = true,
        busy = ui.makingId == Sdk.SidecarGoAppDoBuild,
    )
}

/** Why the last thing asked for was not done, which a screen reader says as it comes. */
internal fun KitColumnScope.problem(words: String?) {
    if (words != null) block("problem") { KitNote(words, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, KitTone.Danger) }
}

// what waits for the person, before anything that is only told
private fun KitColumnScope.asks(ui: GoAppUi, actions: GoAppActions, links: GoAppLinks, onPublish: (GoAppQuestion) -> Unit) {
    ui.questions.forEach { question ->
        block("question:" + question.key) { GoAppQuestionCard(ui, question, actions, links) { onPublish(question) } }
    }
    ui.runs.filter { it.idle }.forEach { run ->
        block("idle:" + run.deviceId) {
            KitAttention(
                stringResource(R.string.go_app_still_needed),
                actions = listOf(
                    KitAction(stringResource(R.string.go_app_keep_running), enabled = ui.makingId.isEmpty()) { actions.keepRunning(run.deviceId) },
                    KitAction(stringResource(R.string.bot_run_stop), danger = true, enabled = ui.canStop) { actions.stop(run.deviceId) },
                ),
                body = if (run.thisDevice) {
                    stringResource(R.string.go_app_still_needed_body)
                } else {
                    stringResource(R.string.go_app_still_needed_on, untrusted(run.deviceName))
                },
            )
        }
    }
}

// where it runs and how that goes, this device first, and what its build does meanwhile
private fun KitColumnScope.now(ui: GoAppUi, actions: GoAppActions) {
    group("now") {
        val several = 1 < ui.runs.count { it.canStop }
        if (ui.runs.isEmpty()) KitRow(title = goAppState(ui.stateId), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        ui.runs.forEach { run -> GoAppRunRow(run, several, ui.canStop, actions) }
        if (ui.build.phaseId.isNotEmpty()) GoAppBuildLine(ui.build)
        if (ui.canRunOn) KitRow(title = goAppRunsOn(ui.runsHere), end = KitEnd.Go(), onClick = { actions.openPlaces(true) })
    }
    ui.runs.filter { it.slow }.forEach { run ->
        block("slow:" + run.deviceId) {
            KitNote(if (run.thisDevice || run.deviceName.isEmpty()) stringResource(R.string.go_app_slow_here) else stringResource(R.string.go_app_slow, untrusted(run.deviceName)))
        }
    }
    if (ui.agentName.isNotEmpty()) block("agent") { KitNote(stringResource(R.string.go_app_built_by, untrusted(ui.agentName))) }
    if (ui.goesOnWithout) block("goes-on") {
        val others = goAppNames(ui.otherNames)
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            KitNote(stringResource(R.string.go_app_goes_on, others))
            if (ui.dataHere) KitNote(stringResource(R.string.go_app_data_here, others))
        }
    }
}

/** One device: what the Go app does there. Only a change of that is read out, never its log. */
@Composable
private fun GoAppRunRow(run: GoAppRun, several: Boolean, canStop: Boolean, actions: GoAppActions) {
    val state = goAppRunState(run)
    val stops = several && run.canStop
    KitRow(
        title = goAppDevice(run.deviceName, run.thisDevice),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        supporting = kitFacts(
            if (stops) state else null,
            if (run.enclave) stringResource(R.string.programs_place_enclave) else null,
            goAppSeen(run.seenAtMillis) ?: if (run.sinceMillis == 0L) null else pageTime(run.sinceMillis),
            untrusted(run.errorText),
        ),
        end = if (stops) {
            KitEnd.Act(KitAction(stringResource(R.string.bot_run_stop), danger = true, enabled = canStop) { actions.stop(run.deviceId) })
        } else {
            KitEnd.Status(goAppDot(run.stateId, away = run.seenAtMillis != 0L), state)
        },
    )
}

/** What a build does now, and how far it is where that is known. */
@Composable
internal fun GoAppBuildLine(build: GoAppBuild) {
    KitProgressLines(
        progress = kitProgress(build.doneCount, failed = 0, build.totalCount),
        dot = KitDot.Working,
        words = goAppPhase(build).orEmpty(),
        modifier = Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.m),
    )
}

// each address whole, with who may open it
private fun KitColumnScope.addresses(ui: GoAppUi, links: GoAppLinks) {
    rows(ui.addresses, key = { "address:" + it.host }) { address ->
        val copy = rememberKitCopy()
        val copies = stringResource(R.string.earnings_copy_address)
        KitRow(
            title = pageAddress(address.host),
            titleLines = 2,
            supporting = kitFacts(goAppAudience(address.audienceId), goAppUntil(address.expiresAtMillis)),
            end = KitEnd.Menu(
                listOf(
                    KitAction(copies) { copy(copies, address.url, false) },
                    KitAction(stringResource(R.string.widget_open)) { links.web(address.url) },
                ),
                stringResource(R.string.burner_more) + " · " + address.host,
            ),
        )
    }
    if (ui.addresses.any { it.strangers }) block("strangers") { KitNote(stringResource(R.string.go_app_strangers)) }
}

// its last lines, and all of them on a page of their own
private fun KitColumnScope.log(ui: GoAppUi, log: GoAppLogUi?, asOf: String?, text: GoAppText, links: GoAppLinks) {
    val lines = log?.rows?.rows.orEmpty().takeLast(log?.tailCount ?: 0)
    title(text.log, key = "log", action = if (log?.hasMore == true) KitAction(text.all, onClick = links::log) else null)
    if (lines.isEmpty()) {
        block("log-none") { GoAppLogNone(log, ui.logDeviceName) }
    } else {
        if (asOf != null) note(asOf, key = "log-as-of")
        group("log-lines") { GoAppLogTail(lines) }
    }
}

// what the person allowed it, each with Withdraw, and what it may spend
private fun KitColumnScope.may(ui: GoAppUi, text: GoAppText, onWithdraw: (GoAppPermission) -> Unit, onBudget: () -> Unit) {
    title(text.may, key = "may")
    if (ui.permissions.isEmpty()) note(text.nothing, key = "may-nothing")
    rows(ui.permissions, key = { "permission:" + it.key }) { permission ->
        val (thing, allows) = goAppPermission(permission)
        KitRow(
            title = thing,
            titleLines = 2,
            supporting = allows,
            end = if (ui.makingId == Sdk.SidecarGoAppDoWithdraw && ui.makingKey == permission.key) {
                KitEnd.Busy(stringResource(R.string.attached_withdraw))
            } else {
                KitEnd.Act(KitAction(stringResource(R.string.attached_withdraw), danger = true, enabled = ui.makingId.isEmpty()) { onWithdraw(permission) })
            },
        )
    }
    if (ui.spends || ui.dayBudgetNanoUsd != 0L || ui.spentTodayNanoUsd != 0L) group("budget") {
        val locale = LocalConfiguration.current.locales[0]
        KitRow(
            title = stringResource(R.string.overrun_daily),
            end = KitEnd.Go(
                if (ui.dayBudgetNanoUsd == 0L) stringResource(R.string.go_app_budget_none) else kitMoney(ui.dayBudgetNanoUsd, KitMoney.Balance, locale),
            ),
            onClick = onBudget,
        )
        KitRow(title = stringResource(R.string.go_app_spent_today), end = KitEnd.Value(kitMoney(ui.spentTodayNanoUsd, KitMoney.Balance, locale)))
    }
}

// always open to see and to edit
private fun KitColumnScope.source(ui: GoAppUi, links: GoAppLinks) {
    group("source") {
        KitRow(
            title = stringResource(R.string.go_app_source),
            supporting = when {
                // it says what it does now, above
                ui.build.phaseId.isNotEmpty() -> null
                ui.faults.count != 0L -> stringResource(R.string.bot_sessions_group_count, stringResource(R.string.go_app_errors), ui.faults.count.toInt())
                ui.build.missingModules.isNotEmpty() || ui.build.toolsErrorId.isNotEmpty() || ui.build.errorText.isNotEmpty() -> stringResource(R.string.go_app_build_failed)
                ui.file?.sourceMoved == true -> stringResource(R.string.go_app_source_moved)
                else -> null
            },
            end = KitEnd.Go(ui.file?.let { bytes(it.byteCount) }),
            onClick = links::source,
        )
    }
}

private fun KitColumnScope.did(ui: GoAppUi, text: GoAppText) {
    if (ui.acts.isEmpty()) return
    title(text.did, key = "did")
    rows(ui.acts, key = { "act:" + it.key }) { act ->
        KitRow(
            title = untrusted(act.thing.ifEmpty { act.call }),
            supporting = kitFacts(if (act.thing.isEmpty()) null else untrusted(act.call), pageTime(act.atMillis)),
            end = when (act.outcomeId) {
                Sdk.SidecarGoAppActRefused -> KitEnd.Status(KitDot.Failed, stringResource(R.string.go_app_refused))
                Sdk.SidecarGoAppActWaiting -> KitEnd.Status(KitDot.Waiting, stringResource(R.string.program_status_waiting))
                Sdk.SidecarGoAppActFailed -> KitEnd.Status(KitDot.Failed, stringResource(R.string.program_status_failed))
                Sdk.SidecarGoAppActUncertain -> KitEnd.Status(KitDot.Waiting, stringResource(R.string.go_app_uncertain))
                else -> KitEnd.None
            },
        )
    }
}
