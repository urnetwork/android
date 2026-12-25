package com.bringyour.network.ui.bot.providers

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFolds
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitPanes
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSection
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitStatus
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.rememberKitFolds
import com.bringyour.sdk.Sdk
import java.util.Locale

/** T60, Model providers: who the network's calls go to, who charged past a budget, and what the network does about it. */
@Composable
internal fun ProviderScreen(ui: ProvidersUi, actions: ProviderActions, onBack: () -> Unit) {
    val open = ui.open
    val beside = LocalWindowLayout.current.isMediumWidthOrWider
    KitScreen(
        title = if (open == null || beside) stringResource(R.string.overrun_title) else open.name,
        onBack = if (open == null || beside) onBack else actions::closeProvider,
    ) {
        KitPanes(
            detail = open?.let { row -> { ProviderDetail(ui, row, actions, named = beside) } },
            onCloseDetail = actions::closeProvider,
        ) {
            ProviderList(ui, actions)
        }
    }
    ui.review?.let { ProviderAsk(it, actions) }
}

@Composable
private fun ProviderList(ui: ProvidersUi, actions: ProviderActions) {
    val words = KitReadWords(empty = stringResource(R.string.overrun_none), failed = stringResource(R.string.overrun_unread))
    val folds = rememberKitFolds(ui.rows.size)
    val states = listOf(
        Sdk.SidecarModelProviderPaused to stringResource(R.string.burner_paused),
        Sdk.SidecarModelProviderStopped to stringResource(R.string.bot_run_stopped),
        Sdk.SidecarModelProviderKept to stringResource(R.string.overrun_kept),
        Sdk.SidecarModelProviderInUse to stringResource(R.string.overrun_active),
    )
    val none = stringResource(R.string.overrun_none)
    val hardware = stringResource(R.string.overrun_hardware)
    val never = stringResource(R.string.overrun_never)
    val admins = stringResource(R.string.overrun_admins)
    KitColumn {
        read(ui.read, words, actions::refresh, skeletonRows = 6) {
            if (ui.open == null) error(ui, actions)
            if (ui.rows.isNotEmpty() && ui.stoppedCount == 0) note(none, "none")
            providers(ui, folds, states, actions)
            if (!ui.canAnswer) note(admins, "admins")
            if (ui.verifiedHardware.isNotEmpty()) {
                title(hardware)
                rows(ui.verifiedHardware, { "verified:$it" }) { KitRow(it) }
                note(never, "never")
            }
        }
    }
}

private fun KitColumnScope.providers(ui: ProvidersUi, folds: KitFolds, states: List<Pair<String, String>>, actions: ProviderActions) {
    sections(
        // a state this build doesn't know goes with those in use
        states.map { (state, title) ->
            KitSection(
                key = state,
                title = title,
                items = ui.rows.filter { row ->
                    row.state == state || (state == Sdk.SidecarModelProviderInUse && states.none { it.first == row.state })
                },
                urgent = state == Sdk.SidecarModelProviderPaused,
            )
        },
        folds,
        key = { it.key },
        selected = { it.key == ui.open?.key },
        plainWhenSmall = true,
    ) { row ->
        KitRow(
            title = row.name,
            pill = tierPill(row.tierId),
            // the state on its own line, then what it cost
            supporting = listOfNotNull(
                stringResource(providerStateWords(row.state)),
                if (row.overrunCount == 0L) null else stringResource(
                    R.string.overrun_total, row.overrunCount, kitMoney(row.overrunNanoUsd, KitMoney.Exact, Locale.getDefault()),
                ),
            ).joinToString("\n"),
            selected = row.key == ui.open?.key,
            end = KitEnd.Go(),
            onClick = { actions.openProvider(row.key) },
        )
    }
}

/** One provider: its state, who decided it, what can be decided now, and its calls that went past a budget. */
@Composable
private fun ProviderDetail(ui: ProvidersUi, row: ProviderUi, actions: ProviderActions, named: Boolean) {
    val failed = stringResource(R.string.overrun_calls_unread)
    val words = KitReadWords(empty = stringResource(R.string.overrun_calls_none), failed = failed)
    val total = stringResource(R.string.overrun_total, row.overrunCount, kitMoney(row.overrunNanoUsd, KitMoney.Exact, Locale.getDefault()))
    KitWindowList(
        ui.overruns,
        failed = failed,
        onOlder = actions::loadOlder,
        onNewer = actions::loadNewer,
        onFollowing = actions::setAtNewest,
        head = {
            if (named) title(row.name, "name")
            error(ui, actions)
            if (row.question && ui.canAnswer) {
                block("question") { ProviderQuestion(row, actions::ask) }
            } else {
                block("state") { ProviderState(row) }
                block("answers") { ProviderAnswers(ui, row, actions) }
            }
            if (row.overrunCount != 0L) title(total, "total")
            read(ui.overrunsRead, words, actions::refresh, key = "overruns", skeletonRows = 4) {}
        },
    ) { call -> OverrunRow(row.name, call) }
}

@Composable
private fun ProviderState(row: ProviderUi) {
    val dot = when (row.state) {
        Sdk.SidecarModelProviderPaused -> KitDot.Caution
        Sdk.SidecarModelProviderStopped -> KitDot.Idle
        else -> KitDot.Good
    }
    KitStatus(
        dot,
        kitFacts(
            stringResource(providerStateWords(row.state)),
            row.answeredBy.ifEmpty { null },
            if (row.answerMillis == 0L) null else pageTime(row.answerMillis),
        ).orEmpty(),
    )
}

/** The answers there are when nothing is asked. Keep using is taken at once, the others open their question first. */
@Composable
private fun ProviderAnswers(ui: ProvidersUi, row: ProviderUi, actions: ProviderActions) {
    if (!ui.canAnswer) {
        KitNote(stringResource(R.string.overrun_admins))
        return
    }
    if (row.stopUnknown) KitNote(stringResource(R.string.overrun_stop_unknown))
    val answers = listOfNotNull(
        if (row.canStop) Sdk.SidecarModelProviderStop else null,
        if (row.canKeep) Sdk.SidecarModelProviderKeep else null,
        if (row.canResume) Sdk.SidecarModelProviderResume else null,
    )
    if (answers.isEmpty()) return
    val button: @Composable (String, KitWeight) -> Unit = { answer, weight ->
        KitButton(
            KitAction(stringResource(providerAnswerWords(answer)), enabled = !row.sending) { actions.ask(row.key, answer) },
            weight,
            fill = true,
            busy = row.sending && weight == KitWeight.Primary,
        )
    }
    if (answers.size == 1) {
        button(answers.single(), KitWeight.Secondary)
    } else {
        KitButtonPair(secondary = { button(answers[0], KitWeight.Secondary) }, primary = { button(answers[1], KitWeight.Primary) })
    }
}

/** The model, when, and what it cost past which budget, whole. */
@Composable
private fun OverrunRow(provider: String, call: OverrunUi) {
    val locale = Locale.getDefault()
    val (budget, period) = overrunBudgetWords(call.budget)
    KitRow(
        title = call.model,
        supporting = listOfNotNull(
            stringResource(
                R.string.overrun_charged,
                provider,
                kitMoney(call.nanoUsd, KitMoney.Exact, locale),
                kitMoney(call.overrunNanoUsd, KitMoney.Exact, locale),
                kitFacts(overrunBudgetName(call) ?: stringResource(budget), period?.let { stringResource(it) }).orEmpty(),
            ),
            if (call.askedModel.isEmpty()) null else stringResource(R.string.overrun_served, call.model, call.askedModel),
        ).joinToString("\n"),
        end = KitEnd.Value(pageTime(call.settleMillis)),
    )
}

/** The question before an answer, by the revision that is shown: a stop first names which models move, and which stop. */
@Composable
private fun ProviderAsk(review: ProviderReviewUi, actions: ProviderActions) {
    val stop = review.answer == Sdk.SidecarModelProviderStop
    KitConfirm(
        title = stringResource(providerAskWords(review.answer), review.name),
        body = stringResource(if (stop) R.string.overrun_effects else R.string.overrun_keep_effect, review.name),
        confirm = KitAction(stringResource(providerAnswerWords(review.answer))) { actions.answer(review.revision) },
        onDismiss = actions::cancelAnswer,
        busy = review.sending,
        extra = {
            review.moves.forEach { move ->
                KitNote(
                    if (move.destination.isEmpty()) {
                        stringResource(R.string.overrun_stops, move.model)
                    } else {
                        stringResource(R.string.overrun_moves, move.model, move.destination)
                    },
                    Modifier.fillMaxWidth().padding(vertical = KitSpace.xs),
                )
            }
            if (review.changed) KitMessage(stringResource(R.string.overrun_changed))
        },
    )
}

/** Why the last answer wasn't taken, until the person has read it. */
private fun KitColumnScope.error(ui: ProvidersUi, actions: ProviderActions) {
    if (ui.errorId.isEmpty() || ui.review != null) return
    block("error") {
        KitMessage(
            stringResource(providerErrorWords(ui.errorId)),
            action = KitAction(stringResource(R.string.got_it), onClick = actions::clearError),
            inCard = true,
        )
    }
}
