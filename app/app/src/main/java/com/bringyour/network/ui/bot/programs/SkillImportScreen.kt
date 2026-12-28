package com.bringyour.network.ui.bot.programs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.kit.rememberKitAskedPage
import com.bringyour.sdk.Sdk

/** What an import's page asks its controller for. */
internal interface SkillImportActions {
    fun refresh() = Unit
    fun ask(actId: String, key: String = "") = Unit
    fun closeAct() = Unit
    fun limit(text: String) = Unit
    fun review() = Unit
    fun accept(reviewVersion: Long, key: String, accepted: Boolean) = Unit
    fun confirm(reviewVersion: Long) = Unit
    fun openFile(reviewVersion: Long, key: String) = Unit
    fun closeFile() = Unit
    fun talk() = Unit

    // a copy whose values can be changed (T56)
    fun change() = Unit
}

/** T57 and T58 in their frame, drawn from state alone: an import, or the act on it that is open. */
@Composable
internal fun SkillImportFrame(ui: SkillImportUi?, host: SidecarHostState, actions: SkillImportActions, onBack: () -> Unit) {
    val read = ui?.read ?: pageReadOf(host)
    val failed = stringResource(R.string.load_failed)
    val words = pageWords(read = read, host = host, empty = failed, failed = failed)
    val item = ui?.item
    val updating = ui?.actId == Sdk.SidecarSkillActUpdate
    val text = importText()
    val asked = ui?.takeIf { updating && it.resultId.isEmpty() }?.terms?.update?.let { rememberKitAskedPage(it.after.values.asked) }
    KitScreen(
        title = if (updating) stringResource(R.string.update) else item?.let { untrusted(it.name) } ?: stringResource(R.string.skills_import),
        onBack = if (updating) actions::closeAct else onBack,
        overflow = if (item == null || updating) emptyList() else importMenu(item, actions),
        foot = when {
            ui == null || item == null -> null
            updating -> ({ ActFoot(ui, stringResource(R.string.update), actions, read = asked == null || asked.read) })
            item.canTalk -> ({
                KitButton(KitAction(stringResource(R.string.skills_talk), onClick = actions::talk), KitWeight.Primary, fill = true, busy = ui.talking)
            })
            item.canRetry -> ({
                KitButton(KitAction(stringResource(R.string.retry)) { actions.ask(Sdk.SidecarSkillActRetry) }, KitWeight.Primary, fill = true)
            })
            else -> null
        },
    ) {
        ReviewColumn(asked, ui?.review ?: ReviewUi()) {
            read(read.shown, words, onRetry = actions::refresh, skeletonRows = 6) {
                if (ui == null || item == null) return@read
                if (updating) update(ui, text, actions) else item(ui, item, text, actions)
            }
        }
    }
    if (ui != null && ui.actId.isNotEmpty() && !updating) ActSheet(ui, actions)
    ui?.file?.let { SkillFileSheet(it, actions::closeFile) }
}

private class ImportPageText(
    val commands: String,
    val month: String,
    val branches: String,
    val sent: String,
    val reach: String,
    val licence: String,
    val runs: String,
    val setupSites: String,
    val commits: String,
    val changes: String,
    val areas: Map<String, String>,
)

@Composable
private fun importText() = ImportPageText(
    commands = stringResource(R.string.skills_commands),
    month = stringResource(R.string.programs_budget),
    branches = stringResource(R.string.skills_branches),
    sent = stringResource(R.string.skills_sent),
    reach = stringResource(R.string.skills_reach),
    licence = stringResource(R.string.skills_licence),
    runs = stringResource(R.string.programs_how),
    setupSites = stringResource(R.string.skills_setup),
    commits = stringResource(R.string.skills_commits),
    changes = stringResource(R.string.templates_changed),
    areas = mapOf(
        "setup" to stringResource(R.string.skills_kind_setup),
        "hooks" to stringResource(R.string.skills_kind_hooks),
        "server" to stringResource(R.string.skills_kind_servers),
        "file" to stringResource(R.string.templates_new_files),
    ),
)

@Composable
private fun importMenu(item: SkillImport, actions: SkillImportActions): List<KitAction> = listOfNotNull(
    KitAction(stringResource(R.string.update)) { actions.ask(Sdk.SidecarSkillActUpdate) },
    KitAction(stringResource(R.string.change), onClick = actions::change),
    if (item.canStop) KitAction(stringResource(R.string.bot_run_stop)) { actions.ask(Sdk.SidecarSkillActStop) } else null,
    KitAction(stringResource(R.string.remove), danger = true) { actions.ask(Sdk.SidecarSkillActRemove) },
)

private fun KitColumnScope.item(ui: SkillImportUi, item: SkillImport, text: ImportPageText, actions: SkillImportActions) {
    item.warning?.let { warning ->
        block("warning") {
            KitAttention(
                title = stringResource(R.string.skills_withdrawn),
                body = warningText(warning),
                actions = listOf(
                    KitAction(stringResource(R.string.update)) { actions.ask(Sdk.SidecarSkillActUpdate) },
                    KitAction(stringResource(R.string.skills_keep)) { actions.ask(Sdk.SidecarSkillActKeep) },
                ),
            )
        }
    }
    if (ui.talkFailed) block("talk-failed") { KitNote(stringResource(R.string.connected_apps_unconfirmed)) }
    group("state") {
        KitRow(
            title = phaseWord(item.phaseId),
            supporting = kitFacts(untrusted(item.setupStep), if (item.hasUpdate) stringResource(R.string.skills_update_available) else null),
        )
        if (item.log.isNotEmpty()) LogRow(item.log)
    }
    title(text.month)
    group("month") { MonthRows(item, actions) }
    facts(text.commands, item.commands, "command")
    if (item.branches.isNotEmpty()) {
        title(text.branches)
        rows(item.branches, key = { "branch:" + it.first }) { (key, pull) ->
            KitRow(
                title = untrusted(pull.branch),
                titleLines = KIT_WHOLE,
                supporting = kitFacts(untrusted(pull.repository), untrusted(pull.title)),
                end = KitEnd.Act(KitAction(stringResource(R.string.skills_pull)) { actions.ask(Sdk.SidecarSkillActPull, key) }),
            )
        }
    }
    item.values?.let { values ->
        group("source") {
            SentenceRow(untrusted(values.source), kitFacts(untrusted(values.ref), values.commit))
            KitRow(
                title = stringResource(R.string.bot_run_models_title),
                supporting = untrusted(values.harness),
                end = KitEnd.Value(untrusted(values.model)),
            )
            KitRow(
                title = stringResource(R.string.skills_runtime),
                supporting = values.runtimeHosts.joinToString { untrusted(it) }.ifEmpty { null },
                end = egressWord(values.egress)?.let { KitEnd.Value(it) } ?: KitEnd.None,
            )
        }
        licences(values.licences, text.licence)
    }
    if (item.usage.isNotEmpty()) {
        title(text.sent)
        rows(item.usage, key = { "use:" + it.host + ":" + it.denied }) { use ->
            KitRow(title = untrusted(use.host), titleLines = KIT_WHOLE, end = KitEnd.Value(if (use.denied) stringResource(R.string.skills_held_back) else bytes(use.byteCount)))
        }
    }
    ui.reach?.let { reach -> group("reach") { DisclosureCardText(text.reach, reach) } }
}

@Composable
private fun LogRow(log: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.skills_log)
    KitRow(title = title, end = KitEnd.Go(), onClick = { open = true })
    if (open) KitSheet(title = title, onDismiss = { open = false }) { KitCode(untrusted(log)) }
}

/** What it spent of this month's limit, and what an hour costs; a limit that is reached can be raised here. */
@Composable
private fun MonthRows(item: SkillImport, actions: SkillImportActions) {
    val locale = LocalConfiguration.current.locales[0]
    val spent = kitMoney(item.spentNanoUsd, KitMoney.Exact, locale)
    KitRow(
        title = stringResource(R.string.skills_spent),
        end = KitEnd.Value(
            if (item.limitNanoUsd == 0L) spent else {
                stringResource(R.string.program_status_progress_count, spent, kitMoney(item.limitNanoUsd, KitMoney.Exact, locale))
            },
        ),
    )
    if (item.canRaise) {
        KitRow(title = stringResource(R.string.skills_raise), end = KitEnd.Go(), onClick = { actions.ask(Sdk.SidecarSkillActRaise) })
    }
    if (item.pricePerHourNanoUsd != 0L) {
        KitRow(title = perHour(item.pricePerHourNanoUsd), supporting = stringResource(R.string.skills_hour))
    }
}

/** The review's button, or what came of the act. */
@Composable
internal fun ActFoot(ui: SkillImportUi, act: String, actions: SkillImportActions, read: Boolean = true) {
    if (ui.resultId.isNotEmpty()) {
        KitButton(KitAction(stringResource(R.string.done), onClick = actions::closeAct), KitWeight.Primary, fill = true)
    } else {
        ReviewFoot(ui.review, act, actions::review, actions::confirm, read)
    }
}

// all of an update: what it asks by itself first, then what can run by itself, then the rest
private fun KitColumnScope.update(ui: SkillImportUi, text: ImportPageText, actions: SkillImportActions) {
    val update = ui.terms?.update
    if (ui.resultId.isNotEmpty()) {
        block("done") { KitMessage(stringResource(R.string.skills_updated)) }
        return
    }
    if (update == null) {
        block("reading") {
            val problem = reviewProblemWords(ui.review.problemId, ui.review.problemDeviceName)
            when {
                problem == null -> KitSkeleton(6)
                // the foot says it, and asking again changes nothing
                ui.review.problemId == Sdk.SidecarReviewProblemNotYet -> Unit
                else -> KitMessage(problem, action = KitAction(stringResource(R.string.retry), onClick = actions::review))
            }
        }
        return
    }
    reviewAsks(ui.review, actions::refresh, actions::accept)
    licences(update.licences, text.licence)
    title(text.changes)
    group("changes") {
        update.changes.forEach { change ->
            KitRow(
                title = fieldWord(change.key),
                supporting = kitFacts(if (change.before.isEmpty()) null else stringResource(R.string.skills_before, changeValue(change.key, change.before))),
                end = KitEnd.Value(changeValue(change.key, change.after)),
            )
        }
        if (update.itemsOn.isNotEmpty()) KitRow(title = stringResource(R.string.skills_items_on), supporting = update.itemsOn.joinToString { untrusted(it) })
        if (update.itemsOff.isNotEmpty()) KitRow(title = stringResource(R.string.skills_items_off), supporting = update.itemsOff.joinToString { untrusted(it) })
    }
    title(text.runs)
    group("values") { ValueRows(update.after, onEdit = null) }
    title(text.month)
    group("offer") { OfferRows(update.after) }
    facts(text.setupSites, update.after.setupSites, "setup")
    update.after.notices.distinct().forEach { note(untrusted(it), key = "notice:$it") }
    for ((area, files) in update.files) {
        title(text.areas[area] ?: area, key = "area:$area")
        rows(files, key = { "file:" + it.key }) { file ->
            KitRow(
                title = untrusted(file.key.substringAfterLast('/')),
                titleLines = KIT_WHOLE,
                supporting = if ('/' in file.key) untrusted(file.key) else null,
                end = KitEnd.Go(
                    when {
                        file.added -> stringResource(R.string.programs_diff_added)
                        file.removed -> stringResource(R.string.programs_diff_removed)
                        else -> null
                    },
                ),
                onClick = { actions.openFile(ui.review.version, file.key) },
            )
        }
    }
    if (update.commits.isNotEmpty()) {
        title(text.commits)
        rows(update.commits, key = { "commit:" + it.commit }) { commit ->
            SentenceRow(untrusted(commit.message), kitFacts(commit.commit.take(12), isoDate(commit.date), untrusted(commit.author)))
        }
    }
}

// a price comes as a number of nano-dollars; all else as its own text
@Composable
private fun changeValue(key: String, value: String): String =
    if (key == Sdk.SidecarSkillChangePrice) value.toLongOrNull()?.let { perHour(it) } ?: untrusted(value) else untrusted(value)

/** Stop, retry, a pull request, a raise, keep and remove: what it does whole, then one button. */
@Composable
private fun ActSheet(ui: SkillImportUi, actions: SkillImportActions) {
    val terms = ui.terms
    val act = when (ui.actId) {
        Sdk.SidecarSkillActStop -> stringResource(R.string.bot_run_stop)
        Sdk.SidecarSkillActRetry -> stringResource(R.string.retry)
        Sdk.SidecarSkillActPull -> stringResource(R.string.skills_pull)
        Sdk.SidecarSkillActRaise -> stringResource(R.string.skills_raise)
        Sdk.SidecarSkillActKeep -> stringResource(R.string.skills_keep)
        else -> stringResource(R.string.remove)
    }
    val done = ui.resultId.isNotEmpty()
    // one line says all there is to a stop, a retry or a removal
    val line = when (ui.actId) {
        Sdk.SidecarSkillActStop -> R.string.skills_snapshot
        Sdk.SidecarSkillActRetry -> R.string.skills_retry
        Sdk.SidecarSkillActRemove -> R.string.skills_remove
        else -> null
    }
    if (line != null && terms != null && !done && ui.review.asks.isEmpty() && ui.review.problemId.isEmpty()) {
        KitConfirm(
            title = act,
            body = stringResource(line),
            confirm = KitAction(act, danger = ui.actId == Sdk.SidecarSkillActRemove, enabled = ui.review.canAct) { actions.confirm(ui.review.version) },
            onDismiss = actions::closeAct,
            busy = ui.review.acting,
        )
        return
    }
    val asked = if (terms == null || done) null else rememberKitAsked(remember(terms) { terms.toString() })
    KitSheet(
        title = act,
        onDismiss = actions::closeAct,
        foot = { ActFoot(ui, act, actions, read = asked == null || asked.read) },
        asked = asked,
    ) { ActContent(ui, actions) }
}

/** The sheet's inside, apart for a screenshot. */
@Composable
internal fun ActContent(ui: SkillImportUi, actions: SkillImportActions) {
    val terms = ui.terms
    when {
        ui.resultId.isNotEmpty() -> KitNote(stringResource(if (ui.resultPending) R.string.bot_run_approval_elsewhere else R.string.done))
        ui.actId == Sdk.SidecarSkillActRaise && terms == null -> FormField(
            stringResource(R.string.skills_limit),
            ui.limitText,
            actions::limit,
            keyboard = KeyboardType.Decimal,
            note = if (ui.limitFits || ui.limitText.isEmpty()) null else stringResource(R.string.skills_limit_unfit),
        )
        terms == null -> if (ui.review.reviewing) KitSkeleton(3)
        else -> TermsText(terms)
    }
}

/** Why a skill was taken out, what to do about it, and when, each its own line. */
@Composable
private fun warningText(warning: SkillWarning): String =
    listOfNotNull(untrusted(warning.reason), untrusted(warning.advice), kitFacts(isoDate(warning.date), warning.commit))
        .filter { it.isNotEmpty() }.joinToString("\n")

@Composable
private fun TermsText(terms: SkillTerms) = Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
    val locale = LocalConfiguration.current.locales[0]
    terms.pull?.let { pull ->
        KitGroup { SentenceRow(untrusted(pull.repository), untrusted(pull.branch) + " → " + untrusted(pull.target)) }
        // what the repository will show, in the words the skill wrote
        KitNote(stringResource(R.string.bot_run_untrusted_text))
        ReviewText(untrusted(pull.title))
        ReviewText(untrusted(pull.body))
        KitGroup {
            KitRow(title = stringResource(R.string.skills_commits), supporting = kitFacts(pull.base, pull.head))
            pull.commits.forEach { SentenceRow(untrusted(it.text), it.name) }
        }
        if (pull.files.isNotEmpty()) KitGroup { pull.files.forEach { SentenceRow(untrusted(it)) } }
    }
    if (terms.actId == Sdk.SidecarSkillActRaise) {
        KitGroup {
            KitRow(title = stringResource(R.string.skills_spent), end = KitEnd.Value(kitMoney(terms.spentNanoUsd, KitMoney.Exact, locale)))
            KitRow(
                title = stringResource(R.string.skills_limit),
                supporting = stringResource(R.string.skills_before, kitMoney(terms.limitNanoUsd, KitMoney.Exact, locale)),
                end = KitEnd.Value(kitMoney(terms.newLimitNanoUsd, KitMoney.Exact, locale)),
            )
        }
    }
    terms.warning?.let { warning ->
        ReviewText(untrusted(warning.reason))
        ReviewText(untrusted(warning.advice))
        KitNote(kitFacts(isoDate(warning.date), warning.commit).orEmpty())
    }
}

@Composable
private fun SkillFileSheet(file: SkillFileText, onDone: () -> Unit) {
    KitSheet(title = untrusted(file.file.key), onDismiss = onDone) {
        when {
            file.loading -> KitSkeleton(4, lines = 1)
            file.failed -> KitNote(stringResource(R.string.load_failed))
            file.binary -> KitNote(stringResource(R.string.skills_binary))
            else -> {
                KitNote("+${kitCount(file.addedCount)} −${kitCount(file.removedCount)}")
                DiffText(file.lines)
            }
        }
    }
}
