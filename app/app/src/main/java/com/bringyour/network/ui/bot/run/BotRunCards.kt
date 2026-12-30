package com.bringyour.network.ui.bot.run

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.window.core.layout.WindowSizeClass
import com.bringyour.network.R
import com.bringyour.network.ui.bot.BotAnswerField
import com.bringyour.network.ui.bot.BotQuestionParts
import com.bringyour.network.ui.bot.review.VerdictText
import com.bringyour.network.ui.bot.tiers.TiersOverAct
import com.bringyour.network.ui.bot.tiers.tierPill
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitActions
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageWritten
import com.bringyour.network.ui.settings.approvals.ApprovalPageParts
import com.bringyour.network.ui.settings.toconfirm.SettingsToConfirmLines
import com.bringyour.sdk.Sdk
import java.util.Date

/** What the person can do to a run's deadline. Each names the run and the revision that was drawn. */
internal interface BotRunDeadlineActions {
    fun extend(card: BotRunCard, minutes: Long) = Unit
    // opens the sheet that asks for another time
    fun change(card: BotRunCard) = Unit
    fun setDue(card: BotRunCard, dueMillis: Long) = Unit
    fun removeDue(card: BotRunCard) = Unit
    fun stop(card: BotRunCard) = Unit
    fun review(card: BotRunCard) = Unit
    fun moveStep(card: BotRunCard, stepId: String, beforeStepId: String) = Unit
    fun moveBack(card: BotRunCard, stepId: String) = Unit
}

/**
 * The run's deadline (T1): where the first pass stands, when it is due, and
 * Extend and Stop now in view. [folded] has them in the row's menu, but for a
 * first pass that waits for the person's word.
 */
@Composable
internal fun BotRunDeadlineCard(ui: BotRunDeadlineUi, actions: BotRunDeadlineActions, onOpen: () -> Unit, folded: Boolean = false) {
    val card = ui.card ?: return
    val ready = 0 < card.readyMillis
    val title = when {
        card.phase == Sdk.SidecarRunStopped -> stringResource(R.string.bot_run_stopped)
        0 < card.overdueMinutes -> stringResource(R.string.bot_deadline_overdue, waitWords(card.overdueMinutes * MINUTE))
        ready -> stringResource(R.string.bot_deadline_ready)
        card.skeletonWorking -> stringResource(R.string.bot_deadline_skeleton)
        0 < card.remainingMinutes -> stringResource(R.string.bot_deadline_estimate, waitWords(card.remainingMinutes * MINUTE))
        else -> stringResource(R.string.bot_deadline_first)
    }
    val due = dueWords(card)
    val delivered = if (ready) stringResource(R.string.bot_deadline_delivered, clockTime(card.readyMillis)) else null
    val parts = when {
        ready && 0 < card.laterCount -> stringResource(R.string.bot_deadline_later) + " " + stringResource(R.string.bot_work_of, card.laterKeptCount, card.laterCount)
        !ready && 0 < card.firstCount -> stringResource(R.string.bot_work_of, card.firstCheckedCount, card.firstCount)
        else -> null
    }
    val idle = ui.act.isEmpty()
    // on its side a phone has the width for the actions beside the time, and no height for them under it
    val layout = LocalWindowLayout.current
    val beside = layout.heightDp < WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND && WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND <= layout.widthDp
    Column {
        KitGroup {
            val buttons = buildList {
                if (card.canReview) add(KitAction(stringResource(R.string.bot_deadline_reviewed), enabled = idle) { actions.review(card) })
                if (card.canExtend) add(KitAction("+" + waitWords(SHORT_EXTENSION * MINUTE), enabled = idle) { actions.extend(card, SHORT_EXTENSION) })
                if (card.canStop) add(KitAction(stringResource(R.string.bot_deadline_stop), danger = true, enabled = idle) { actions.stop(card) })
                if (card.canExtend) add(KitAction("+" + waitWords(LONG_EXTENSION * MINUTE), enabled = idle) { actions.extend(card, LONG_EXTENSION) })
                if (card.canChangeDue) add(KitAction(stringResource(R.string.change), enabled = idle) { actions.change(card) })
                if (card.canChangeDue && 0 < card.dueMillis) add(KitAction(stringResource(R.string.bot_deadline_none), enabled = idle) { actions.removeDue(card) })
            }
            val inMenu = folded && !card.canReview && buttons.isNotEmpty()
            val time = @Composable { modifier: Modifier ->
                KitRow(
                    title = title,
                    modifier = modifier,
                    supporting = kitFacts(due.takeUnless { ready && card.dueMillis <= 0 }, delivered, parts),
                    end = when {
                        !idle -> KitEnd.Busy(stringResource(R.string.loading))
                        inMenu -> KitEnd.Menu(buttons, stringResource(R.string.bot_deadline_extend))
                        else -> KitEnd.Go()
                    },
                    onClick = onOpen,
                )
            }
            val decide = @Composable { modifier: Modifier ->
                KitActions(buttons, stringResource(R.string.bot_deadline_extend), modifier.padding(horizontal = KitSpace.s), lead = KitWeight.Text)
            }
            if (inMenu) {
                time(Modifier)
            } else if (beside && buttons.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    time(Modifier.weight(1f))
                    decide(Modifier.width(IntrinsicSize.Max))
                }
            } else {
                time(Modifier)
                if (buttons.isNotEmpty()) decide(Modifier)
            }
        }
        if (ui.failedAct.isNotEmpty()) FailedLine(ui.failedReason)
    }
}

/** When the run is due and who said so: the person, or the agent's own proposal (T33). */
@Composable
internal fun dueWords(card: BotRunCard): String {
    if (card.dueMillis <= 0) return stringResource(R.string.bot_deadline_none)
    val from = when (card.dueFrom) {
        Sdk.SidecarRunDuePerson -> R.string.bot_agents_you
        Sdk.SidecarRunDueProposal -> R.string.plan_agent_proposal
        Sdk.SidecarRunDueDefault -> R.string.bot_deadline_default
        Sdk.SidecarRunDueProgram -> R.string.bot_agent_program
        Sdk.SidecarRunDueParent -> R.string.bot_deadline_parent
        Sdk.SidecarRunDueSpec -> R.string.bot_deadline_spec
        else -> null
    }
    return kitFacts(stringResource(R.string.bot_deadline_due, clockTime(card.dueMillis)), from?.let { stringResource(it) }).orEmpty()
}

/** A run without a deadline says what it understood by its goal alone, which opens the whole (T33). */
@Composable
internal fun BotRunIntentRow(intent: BotRunIntent, onOpen: () -> Unit, folded: Boolean = false) {
    KitGroup {
        KitRow(title = stringResource(R.string.plan_understood), supporting = intent.goal.ifEmpty { intent.ask }, supportingLines = if (folded) 1 else 2, end = KitEnd.Go(), onClick = onOpen)
    }
}

/** What the run understood (T33), said before it starts and kept in reach while it works. */
@Composable
internal fun BotRunIntentParts(intent: BotRunIntent) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        if (intent.goal.isNotEmpty()) Text(intent.goal, style = KitType.body)
        IntentPart(R.string.plan_request, intent.asks.ifEmpty { listOf(intent.ask to "") })
        IntentPart(R.string.plan_done_when, listOf(intent.done to ""))
        IntentPart(R.string.bot_deadline_first, intent.firstPass.map { it to "" })
        if (0 < intent.firstPassMinutes) KitNote(stringResource(R.string.bot_deadline_estimate, waitWords(intent.firstPassMinutes * MINUTE)))
        IntentPart(R.string.bot_deadline_later, intent.later)
        IntentPart(R.string.plan_offer, intent.offers)
        IntentPart(R.string.plan_assumption, intent.unclear)
    }
}

@Composable
private fun IntentPart(title: Int, parts: List<Pair<String, String>>) {
    val shown = parts.filter { it.first.isNotBlank() }
    if (shown.isEmpty()) return
    KitSectionTitle(stringResource(title), Modifier.padding(top = KitSpace.s))
    KitGroup {
        // what the run goes by is shown whole, where a row's title is cut
        shown.forEach { (text, detail) ->
            Column(Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.m)) {
                Text(text, style = KitType.body)
                if (detail.isNotBlank()) KitNote(detail)
            }
        }
    }
}

/** One question of the run (T32): it waits with its answers, or says what it came to. */
@Composable
internal fun BotRunQuestionCard(question: BotRunQuestion, actions: BotRunQuestionActions) {
    val waits = question.state == Sdk.SidecarRunQuestionWaiting
    val sending = question.state == Sdk.SidecarRunQuestionSending
    if (!waits && !sending) {
        QuestionOutcome(question)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        if (question.tainted) KitNote(stringResource(R.string.bot_run_untrusted_text))
        BotQuestionParts(
            question.parts,
            enabled = !sending,
            onChoose = { part, option, chosen -> actions.choose(question.key, part, option, chosen) },
            onOther = { part, chosen, text -> actions.setOther(question.key, part, chosen, text) },
        )
        val working = if (question.working) stringResource(R.string.plan_work_continues) else null
        val until = if (0 < question.deadlineMillis) stringResource(R.string.bot_question_answer_by, clockTime(question.deadlineMillis)) else null
        kitFacts(working, until)?.let { KitNote(it) }
        if (question.failedReason.isNotEmpty()) FailedLine(question.failedReason)
        val buttons = buildList {
            if (!question.oneTap || question.canSend) {
                add(KitAction(stringResource(R.string.send), enabled = question.canSend && !sending) { actions.send(question.key) })
            }
            if (question.canSendRecommended) add(KitAction(stringResource(R.string.plan_use_recommendation), enabled = !sending) { actions.sendRecommended(question.key) })
        }
        KitActions(buttons, stringResource(R.string.send))
    }
}

@Composable
private fun QuestionOutcome(question: BotRunQuestion) {
    val state = when (question.state) {
        Sdk.SidecarRunQuestionDecided -> stringResource(R.string.plan_decided)
        Sdk.SidecarRunQuestionWithdrawn -> stringResource(R.string.plan_withdrawn)
        Sdk.SidecarRunQuestionAnswered -> stringResource(R.string.bot_run_request_answered)
        else -> stringResource(R.string.plan_unanswered)
    }
    KitGroup {
        KitRow(
            title = question.parts.firstOrNull()?.question.orEmpty(),
            supporting = kitFacts(listOf(state, question.why) + question.answers.map { it.second }),
        )
    }
}

internal interface BotRunQuestionActions {
    fun choose(key: String, part: Int, option: Int, chosen: Boolean) = Unit
    fun setOther(key: String, part: Int, chosen: Boolean, text: String) = Unit
    fun send(key: String) = Unit
    fun sendRecommended(key: String) = Unit
}

/** The answers to what the run waits for. */
internal interface BotRunRequestActions {
    fun choose(key: String, option: String) = Unit
    fun confirm(key: String, confirmed: Boolean) = Unit
    fun setText(key: String, text: String) = Unit
    fun sendText(key: String) = Unit
    fun cancel(key: String) = Unit
    // opens the whole of what is accepted
    fun openDisclosure(key: String) = Unit
    fun acknowledge(key: String, disclosure: BotRunDisclosure) = Unit
    fun setAlwaysWait(plan: String, wait: Boolean) = Unit
    fun retry() = Unit
}

/** What the run waits for the person to say: a choice, a yes or no, a word, or a notice to read (T22). A plan's limit is T23. */
@Composable
internal fun BotRunRequestCard(
    request: BotRunRequest,
    actions: BotRunRequestActions,
    openKey: ((String) -> Unit)? = null,
    openBalance: (() -> Unit)? = null,
    // the connected services, with what the agent asks for chosen
    openService: ((AskedService) -> Unit)? = null,
) {
    val enabled = request.canAnswer && !request.sending
    if (request.purpose == Sdk.SidecarRunPurposeDeliveryReview) {
        BotRunReview(request, enabled, actions)
        return
    }
    if (request.purpose == Sdk.SidecarRunPurposeSettings) {
        BotRunSettings(request, enabled, actions)
        return
    }
    val cancel = KitAction(stringResource(R.string.cancel), enabled = request.canCancel && !request.sending) { actions.cancel(request.key) }
    val limit = request.purpose == Sdk.SidecarRunPurposePlanLimit
    val ofKey = request.purpose == Sdk.SidecarRunPurposeProviderKey
    val failed = request.purpose == Sdk.SidecarRunPurposeModelFailure
    // its model's tier was switched off while it ran
    val ofTier = request.reason == "tier"
    val cause = if (failed) threadFailedWords(request.code) else null
    val title = when {
        ofTier -> stringResource(R.string.model_tiers_run_stopped)
        limit -> stringResource(R.string.plan_limit_title, request.plan)
        ofKey -> keyStopWords(request)
        failed && request.model.isNotEmpty() -> stringResource(R.string.bot_run_model_stopped, pageName(request.model))
        // a run on another device doesn't say which
        failed -> stringResource(R.string.bot_run_model_stopped_unnamed)
        request.purpose == Sdk.SidecarRunPurposeModel -> stringResource(R.string.bot_run_another_model)
        request.purpose == Sdk.SidecarRunPurposeProvider -> stringResource(R.string.bot_run_another_provider)
        request.purpose == Sdk.SidecarRunPurposeProviderScope && request.provider.isNotEmpty() ->
            stringResource(R.string.bot_run_provider_for, pageName(request.provider), pageName(request.model))
        request.purpose == Sdk.SidecarRunPurposePaidModel -> stringResource(R.string.bot_run_choose_paid)
        request.title.isNotEmpty() -> pageWritten(request.title)
        else -> stringResource(R.string.bot_run_request_title)
    }
    val body = listOfNotNull(
        if (request.untrusted) stringResource(R.string.bot_run_untrusted_text) else null,
        // of a key the title says it, in the person's language, and of a failed model its cause
        if (cause != null) stringResource(cause) else pageWritten(request.message).ifEmpty { null }.takeUnless { ofKey },
        if (failed && request.buyer.isNotEmpty()) stringResource(R.string.bot_run_credit_from, pageName(request.buyer)) else null,
        if (limit) limitWords(request) else null,
        if (request.providerText.isNotEmpty() && (ofKey || failed && request.providerKeyName.isNotEmpty())) stringResource(R.string.provider_key_said, request.providerKeyName) + "\n" + pageWritten(request.providerText) else null,
        if (request.maybeCharged) stringResource(R.string.bot_run_maybe_charged) else null,
    ).joinToString("\n\n").ifEmpty { null }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        when (request.kind) {
            Sdk.SidecarRunRequestSelect -> {
                KitAttention(title, actions = if (request.canCancel) listOf(cancel) else emptyList(), body = body)
                KitGroup {
                    if (ofKey && openKey != null && request.providerKey.isNotEmpty()) {
                        // the key is mended on its own page, and "Try again" goes on with it after that
                        KitRow(keyMendWords(request), titleLines = KIT_WHOLE, enabled = enabled, end = KitEnd.Go(), onClick = { openKey(request.providerKey) })
                    }
                    request.options.forEach { option ->
                        KitRow(
                            // an answer is chosen by its words, and a paid model by its price
                            title = choiceWords(option, request),
                            pill = tierPill(option.tierId),
                            titleLines = KIT_WHOLE,
                            enabled = enabled,
                            end = KitEnd.Go(),
                            onClick = {
                                // credit is added on its own page, and the question stays for "Retry" after that
                                if (option.choice == Sdk.SidecarRunChoiceAddCredit && openBalance != null) openBalance() else actions.choose(request.key, option.option)
                            },
                        )
                    }
                    if (request.usageUrl.isNotEmpty()) {
                        val links = LocalUriHandler.current
                        KitRow(stringResource(R.string.plans_manage_usage), end = KitEnd.Go(), onClick = { runCatching { links.openUri(request.usageUrl) } })
                    }
                    if (request.canAlwaysWait) {
                        KitRow(
                            title = stringResource(R.string.plan_limit_always_wait),
                            end = KitEnd.Switch(request.alwaysWait) { actions.setAlwaysWait(request.plan, it) },
                        )
                    }
                }
                if (request.alwaysWaitFailed) FailedLine("")
            }
            Sdk.SidecarRunRequestConfirm -> KitAttention(
                title,
                actions = listOf(KitAction(stringResource(R.string.yes), enabled = enabled) { actions.confirm(request.key, true) }),
                refuse = KitAction(stringResource(R.string.no), enabled = enabled) { actions.confirm(request.key, false) },
                body = body,
            )
            Sdk.SidecarRunRequestInput -> {
                KitAttention(title, actions = emptyList(), body = body)
                BotAnswerField(request.text, request.placeholder.ifEmpty { stringResource(R.string.bot_thr_reply) }, enabled = !request.sending) {
                    actions.setText(request.key, it)
                }
                KitActions(listOf(KitAction(stringResource(R.string.send), enabled = enabled) { actions.sendText(request.key) }, cancel), title)
            }
            Sdk.SidecarRunRequestDisclosure -> KitAttention(
                title,
                actions = listOf(
                    KitAction(stringResource(R.string.bot_run_read_notice), enabled = !request.sending) { actions.openDisclosure(request.key) },
                    KitAction(stringResource(R.string.bot_run_not_now), enabled = cancel.enabled, onClick = cancel.onClick),
                ),
                body = listOfNotNull(body, stringResource(R.string.bot_run_notice_asks)).joinToString("\n\n"),
            )
            // the run waits for the tiers' page, which its own session opens by itself
            Sdk.SidecarRunRequestModelTiers -> {
                var reading by rememberSaveable(request.key) { mutableStateOf(false) }
                KitAttention(
                    stringResource(R.string.model_tiers_waits),
                    actions = listOf(KitAction(stringResource(R.string.model_tiers_see)) { reading = true }) + if (request.canCancel) listOf(cancel) else emptyList(),
                )
                if (reading) TiersOverAct(onNotNow = { reading = false }, onAccepted = { reading = false })
            }
            Sdk.SidecarRunRequestConnect -> if (request.connect != null && openService != null) {
                BotRunConnect(
                    request.connect,
                    notNow = KitAction(stringResource(R.string.bot_run_not_now), enabled = cancel.enabled, onClick = cancel.onClick),
                    onConnect = { openService(request.connect) },
                )
            } else {
                AnsweredElsewhere(title, body, cancel.takeIf { request.canCancel })
            }
            // one that this build does not know
            else -> AnsweredElsewhere(title, body, cancel.takeIf { request.canCancel })
        }
        if (request.failedReason.isNotEmpty()) FailedLine(request.failedReason)
    }
}

@Composable
private fun AnsweredElsewhere(title: String, body: String?, cancel: KitAction?) =
    KitAttention(title, actions = listOfNotNull(cancel), body = listOfNotNull(body, stringResource(R.string.bot_run_request_elsewhere)).joinToString("\n\n"))

// T70's order; one that this app does not know stands first, in its own words
private val reviewOrder = listOf(Sdk.SidecarRunChoiceSendAnyway, Sdk.SidecarRunChoiceRetry, Sdk.SidecarRunChoiceStop)

/** What the run made did not pass its review (T70): the reviewer's reasons and what would go out, whole, and then what to do with it. */
@Composable
private fun BotRunReview(request: BotRunRequest, enabled: Boolean, actions: BotRunRequestActions) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        KitAttention(stringResource(R.string.delivery_review_failed), actions = emptyList(), body = stringResource(R.string.delivery_review_reading))
        if (request.review == null) KitCode(request.message, words = true) else KitGroup { VerdictText(request.review) }
        KitGroup {
            request.options.sortedBy { reviewOrder.indexOf(it.choice) }.forEach { option ->
                KitRow(title = choiceWords(option, request), titleLines = KIT_WHOLE, enabled = enabled, end = KitEnd.Go(), onClick = { actions.choose(request.key, option.option) })
            }
        }
        if (request.failedReason.isNotEmpty()) FailedLine(request.failedReason)
    }
}

/** The run's models wait until the person confirms what a removed device may have set. Its message is a terminal's, and says nothing that these don't. */
@Composable
private fun BotRunSettings(request: BotRunRequest, enabled: Boolean, actions: BotRunRequestActions) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        KitAttention(
            stringResource(R.string.settings_confirm_run_title),
            actions = request.options.map { option ->
                KitAction(choiceWords(option, request), enabled = enabled, agrees = option.choice != Sdk.SidecarRunChoiceStop) { actions.choose(request.key, option.option) }
            },
            request = request.settings.toString(),
            details = { SettingsToConfirmLines(request.settings) },
        )
        if (request.failedReason.isNotEmpty()) FailedLine(request.failedReason)
    }
}

/** Why a run stopped at one of the person's own provider keys. */
@Composable
private fun keyStopWords(request: BotRunRequest): String = stringResource(
    when (request.providerKeyStop) {
        Sdk.SidecarRunKeyStopLimit -> R.string.provider_key_run_limit
        Sdk.SidecarRunKeyStopProviderLimit -> R.string.provider_key_error_limit
        else -> R.string.provider_key_refused
    },
    request.providerKeyName,
)

/** What makes that key work again, on its page. */
@Composable
private fun keyMendWords(request: BotRunRequest): String = when (request.providerKeyStop) {
    Sdk.SidecarRunKeyStopLimit -> stringResource(R.string.provider_key_raise)
    Sdk.SidecarRunKeyStopProviderLimit -> stringResource(R.string.provider_key_raise_there, request.providerKeyName)
    else -> stringResource(R.string.provider_key_replace_it)
}

@Composable
private fun limitWords(request: BotRunRequest): String {
    val reset = if (0 < request.resetMillis) stringResource(R.string.plan_limit_resets, clockTime(request.resetMillis)) else stringResource(R.string.plan_limit_resets_unknown)
    val again = if (0 < request.retryMillis) stringResource(R.string.plans_retry_at, request.planCompany, clockTime(request.retryMillis)) else null
    return listOfNotNull(reset, again, stringResource(R.string.plan_limit_nothing_yet)).joinToString("\n")
}

/** An answer the app has words for; else the program's own. */
@Composable
private fun choiceWords(option: BotRunRequestOption, request: BotRunRequest): String = when (option.choice) {
    // the model itself, or the way to the list of them
    Sdk.SidecarRunChoicePaidModel -> option.price?.let { modelPriceWords(it) } ?: stringResource(R.string.bot_run_choose_paid)
    Sdk.SidecarRunChoiceLocalModel -> stringResource(R.string.bot_run_use_local)
    Sdk.SidecarRunChoiceRetry -> stringResource(if (request.purpose == Sdk.SidecarRunPurposePlanLimit) R.string.plans_try_again else R.string.retry)
    Sdk.SidecarRunChoiceAnotherModel -> stringResource(R.string.bot_run_another_model)
    Sdk.SidecarRunChoiceAnotherProvider -> stringResource(R.string.bot_run_another_provider)
    Sdk.SidecarRunChoiceAddCredit -> stringResource(R.string.compute_add_credit)
    Sdk.SidecarRunChoiceRaiseBudget -> stringResource(R.string.bot_run_raise_budget)
    Sdk.SidecarRunChoiceOnce -> stringResource(R.string.approval_word_once)
    Sdk.SidecarRunChoiceAlways -> stringResource(R.string.always)
    // it can't wait for a time that nobody gave: it waits, and asks again
    Sdk.SidecarRunChoiceWaitForReset -> stringResource(if (0 < request.resetMillis) R.string.plan_limit_wait else R.string.plan_limit_wait_unknown)
    Sdk.SidecarRunChoiceStop -> stringResource(R.string.bot_run_stop)
    Sdk.SidecarRunChoiceConfirmSettings -> stringResource(R.string.settings_confirm_do)
    Sdk.SidecarRunChoiceSteer -> stringResource(R.string.plan_steer)
    Sdk.SidecarRunChoiceSendAnyway -> stringResource(R.string.delivery_review_send_anyway)
    else -> pageWritten(option.label)
}

@Composable
private fun modelPriceWords(cost: BotRunModelPrice): String =
    stringResource(R.string.plan_limit_paid, cost.model, price(cost.inputNanoUsd), price(cost.outputNanoUsd))

/** An answer or a change that was not taken, and why. */
@Composable
internal fun FailedLine(reason: String) {
    val words = stringResource(
        when (reason) {
            "offline" -> R.string.bot_thr_offline
            "changed" -> R.string.bot_thr_changed
            else -> R.string.bot_run_answer_failed
        },
    )
    KitNote(words, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

/** "3:40 PM", with its day where it is not today. */
@Composable
internal fun clockTime(atMillis: Long): String {
    val context = LocalContext.current
    val time = DateFormat.getTimeFormat(context).format(Date(atMillis))
    return if (android.text.format.DateUtils.isToday(atMillis)) time else DateFormat.getMediumDateFormat(context).format(Date(atMillis)) + " " + time
}

internal const val MINUTE = 60_000L
private const val SHORT_EXTENSION = 15L
private const val LONG_EXTENSION = 60L

/** Which of the person's other devices can answer, by name, and never that one of them is on: nobody knows that. */
@Composable
internal fun answerElsewhereWords(devices: List<String>, more: Boolean): String {
    val names = devices.map(::pageName)
    return when {
        names.isEmpty() -> stringResource(R.string.bot_run_request_elsewhere)
        names.size == 1 -> stringResource(R.string.bot_run_answer_on_one, names[0])
        more -> stringResource(R.string.bot_run_answer_on_more, names[0], names[1])
        names.size == 2 -> stringResource(R.string.bot_run_answer_on_two, names[0], names[1])
        else -> stringResource(R.string.bot_run_answer_on_three, names[0], names[1], names[2])
    }
}

/** An approval that this device may not decide: what is asked, whole, and where to decide. One that is cut says so. */
@Composable
internal fun BotApprovalElsewhere(approval: BotThreadApproval) {
    KitAttention(
        title = stringResource(R.string.bot_run_approval_title),
        actions = emptyList(),
        body = listOfNotNull(
            if (approval.tainted && !approval.page.saysOutside) stringResource(R.string.private_outside) else null,
            if (approval.parked) stringResource(R.string.bot_run_carries_on) else null,
            answerElsewhereWords(approval.devices, approval.moreDevices),
            if (approval.shortened) stringResource(R.string.bot_run_approval_cut) else null,
        ).joinToString("\n"),
        details = { ApprovalPageParts(approval.page, approval.text) },
    )
}

/** Under the cards that say a device was offline when the person went on here: from now on nothing waits for them because of it. It answers no card. */
@Composable
internal fun BotStopAsking(stopAskingId: String, onStop: () -> Unit) {
    if (stopAskingId.isEmpty() || stopAskingId == Sdk.SidecarThreadStopAskingStopped) return
    if (stopAskingId == Sdk.SidecarThreadStopAskingFailed) FailedLine("")
    KitButton(
        KitAction(stringResource(R.string.bot_run_stop_asking_away), onClick = onStop), KitWeight.Text,
        busy = stopAskingId == Sdk.SidecarThreadStopAskingAsking,
    )
}
