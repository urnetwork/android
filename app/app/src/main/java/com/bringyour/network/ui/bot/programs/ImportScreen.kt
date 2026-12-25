package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.rememberKitAskedPage
import com.bringyour.sdk.Sdk
import java.util.Locale

/** What the import page asks its controller for. */
internal interface ImportActions {
    // reads the file again
    fun review() = Unit
    fun model(reviewVersion: Long, agent: String, model: String) = Unit
    fun add(reviewVersion: Long) = Unit

    // another file
    fun pick() = Unit
}

/**
 * T17 in its frame, drawn from state alone: what the file holds, each agent on
 * its own card, and Add. [away] is the host's state while there is no
 * controller to read the file: the page says that.
 */
@Composable
internal fun ImportFrame(ui: ImportUi, actions: ImportActions, onBack: () -> Unit, away: SidecarHostState? = null) {
    if (away != null) return AwayFrame(stringResource(R.string.programs_import), away, onBack)
    val file = ui.file
    var picking by rememberSaveable { mutableStateOf("") }
    val text = ImportText(
        notice = stringResource(R.string.programs_import_notice),
        untrusted = stringResource(R.string.bot_run_untrusted_text),
        agents = stringResource(R.string.bot_agents_title),
    )
    // another wrote the file, and the model picked for an agent changes nothing in it
    val asked = file?.let { rememberKitAskedPage(it.sha256) }
    KitScreen(
        title = stringResource(R.string.programs_import),
        onBack = onBack,
        foot = if (file == null) null else ({ ReviewFoot(ui.review, stringResource(R.string.programs_add), actions::review, actions::add, read = asked?.read == true) }),
    ) {
        ReviewColumn(asked, ui.review) {
            when {
                file != null -> {
                    note(text.notice, key = "notice")
                    file(ui, file, text) { picking = it }
                }
                ui.failed -> block("unread") {
                    KitMessage(
                        stringResource(R.string.programs_import_unreadable),
                        action = KitAction(stringResource(R.string.programs_import_file), onClick = actions::pick),
                    )
                }
                ui.unpicked -> block("unpicked") {
                    KitButton(KitAction(stringResource(R.string.programs_import_file), onClick = actions::pick), KitWeight.Secondary, fill = true)
                }
                ui.review.reviewing || ui.review.problemId.isEmpty() -> block("reading") { KitSkeleton(5) }
                else -> block("unread") {
                    val refused = ui.review.problemId == Sdk.SidecarReviewProblemRefused
                    KitMessage(
                        if (refused) stringResource(R.string.programs_import_unreadable) else reviewProblemWords(ui.review.problemId, ui.review.problemDeviceName).orEmpty(),
                        action = if (refused) {
                            KitAction(stringResource(R.string.programs_import_file), onClick = actions::pick)
                        } else {
                            KitAction(stringResource(R.string.retry), onClick = actions::review)
                        },
                    )
                }
            }
        }
    }
    val agent = file?.agents?.firstOrNull { it.name == picking && it.needsModel }
    if (file != null && agent != null) {
        KitSheet(title = untrusted(agent.name), onDismiss = { picking = "" }) {
            KitGroup {
                file.models.forEach { model ->
                    KitRow(
                        title = untrusted(model),
                        end = KitEnd.Choice(model == agent.chosenModel),
                        onClick = {
                            actions.model(ui.review.version, agent.name, model)
                            picking = ""
                        },
                    )
                }
            }
        }
    }
}

private class ImportText(val notice: String, val untrusted: String, val agents: String)

private fun KitColumnScope.file(ui: ImportUi, file: ImportFile, text: ImportText, onPick: (String) -> Unit) {
    group("file") {
        // all that is said here is the file's own word
        KitRow(title = untrusted(file.name), titleLines = KIT_WHOLE, supporting = kitFacts(text.untrusted, untrusted(file.description)))
        if (file.templateOrigin.isNotEmpty()) {
            KitRow(title = stringResource(R.string.programs_template_name), end = KitEnd.Value(untrusted(file.templateOrigin)))
        }
        // neither comes along: said here, not found out later
        file.trigger?.let { KitRow(title = stringResource(R.string.programs_schedule), supporting = untrusted(it), end = KitEnd.Value(stringResource(R.string.off))) }
        file.historyByteCount?.let {
            KitRow(
                title = stringResource(R.string.epoch_history),
                supporting = if (it == 0L) null else bytes(it),
                end = KitEnd.Value(stringResource(R.string.programs_stays_in_file)),
            )
        }
        KitRow(title = stringResource(R.string.programs_file_digest), supporting = file.sha256)
    }
    title(text.agents)
    file.agents.forEach { agent ->
        group("agent:" + agent.name) { AgentRows(agent, ui.review.acting) { onPick(agent.name) } }
    }
}

/** One agent: what the core says of it, the model it needs, what it may use, and what it may spend. */
@Composable
private fun AgentRows(agent: ImportAgent, acting: Boolean, onPick: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    KitRow(
        title = untrusted(agent.name),
        titleLines = KIT_WHOLE,
        supporting = kitFacts(untrusted(agent.role), untrusted(agent.profile), untrusted(agent.checkText)),
        end = if (agent.needsModel) KitEnd.None else KitEnd.Value(untrusted(agent.model)),
    )
    if (agent.needsModel) {
        SentenceRow(stringResource(if (agent.needsPlan) R.string.programs_model_on_plan else R.string.programs_model_refused, untrusted(agent.model)))
        KitRow(
            title = stringResource(R.string.programs_choose_model),
            end = KitEnd.Go(untrusted(agent.chosenModel).ifEmpty { null }),
            enabled = !acting,
            onClick = onPick,
        )
    }
    KitRow(
        title = stringResource(R.string.programs_tools),
        supporting = kitFacts(
            if (agent.profileTools) stringResource(R.string.programs_profile_tools) else null,
            agent.tools.joinToString { untrusted(it) }.ifEmpty { stringResource(R.string.none) },
        ),
    )
    if (agent.droppedTools.isNotEmpty()) {
        KitRow(title = stringResource(R.string.programs_dropped_tools), supporting = agent.droppedTools.joinToString { untrusted(it) })
    }
    agent.budget?.let { budget ->
        KitRow(
            title = stringResource(R.string.programs_budget),
            supporting = kitFacts(
                budgetWords(budget, locale),
                if (agent.budgetLowered) {
                    stringResource(R.string.programs_budget_lowered, agent.fileBudget?.let { budgetWords(it, locale) }.orEmpty())
                } else {
                    null
                },
            ),
        )
    }
}

/** "$0.50 a run · $4 a month"; a kind with no limit is left out. */
@Composable
private fun budgetWords(budget: ImportBudget, locale: Locale): String = kitFacts(
    limitWords(R.string.bot_wait_holds_run, budget.runNanoUsd, locale),
    limitWords(R.string.programs_day, budget.dayNanoUsd, locale),
    limitWords(R.string.programs_month, budget.monthNanoUsd, locale),
) ?: stringResource(R.string.none)

@Composable
private fun limitWords(title: Int, nanoUsd: Long, locale: Locale): String? =
    if (nanoUsd == 0L) null else stringResource(title) + " " + kitMoney(nanoUsd, KitMoney.Exact, locale)
