package com.bringyour.network.ui.bot.run

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.agents.BotApprovalCard
import com.bringyour.network.ui.bot.leftopen.botLeftOpenIndicator
import com.bringyour.network.ui.bot.review.DeliveryCard
import com.bringyour.network.ui.bot.tiers.TiersOverAct
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Sdk

/**
 * T1 over the sdk's controllers ([pages]), with its sheets. [onOpen] opens the
 * page that a command asked for, and [onFirstPass] tells the person that a
 * first result is ready.
 */
@Composable
internal fun BotRunHere(
    pages: BotRunPages,
    calls: BotRunCalls,
    host: SidecarHostState,
    routes: BotRunRoutes,
    links: BotThreadLinks,
    onOpen: (BotRunOpen) -> Unit,
    onFirstPass: (BotRunFirstPass) -> Unit,
    // the bar of the session's program (T26), and what else stands over the composer
    work: (@Composable (low: Boolean) -> Unit)? = null,
    aside: (@Composable () -> Unit)? = null,
) {
    val ui = pages.run.shown()
    val thread = pages.thread?.shown()
    val agentId = ui?.session?.agentId.orEmpty()
    // each follows the session shown: what it still has of the last one doesn't show
    val deadline = pages.deadline.shown()?.takeIf { it.agentId == agentId && agentId.isNotEmpty() }
    val questions = pages.questions.shown()?.takeIf { it.agentId == agentId && agentId.isNotEmpty() }
    val requests = pages.requests.shown()?.takeIf { it.agentId == agentId && agentId.isNotEmpty() }
    val approvals = pages.approvals.shown()?.takeIf { it.agentId == agentId && agentId.isNotEmpty() }?.approvals.orEmpty()
    val lines = requests?.disclosureLines.orEmpty()
    // a search's results show with the line of who saw it, which is read once a row names it
    val disclosures = remember(lines, requests != null) {
        object : BotDisclosureWords {
            override fun line(id: String): String? = lines[id]
            override fun read(id: String) = calls.readDisclosure(id)
        }
    }
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var draftVersion by rememberSaveable { mutableLongStateOf(0) }
    var details by remember { mutableStateOf(false) }
    val holder = pages.run.holder
    // a controller opened anew, as after a background, is told what the field holds
    LaunchedEffect(holder) { if (holder != null && draft.text.isNotEmpty()) calls.setDraft(draft.text) }
    // sent, or taken for a command: the controller's draft replaces what was typed
    LaunchedEffect(ui?.draftVersion) {
        if (ui != null && ui.draftVersion != draftVersion) {
            if (draftVersion < ui.draftVersion) draft = TextFieldValue(ui.draft, TextRange(ui.draft.length))
            draftVersion = ui.draftVersion
        }
    }
    LaunchedEffect(ui?.open) {
        ui?.open?.let {
            onOpen(it)
            calls.screenOpened()
        }
    }
    LaunchedEffect(ui?.firstPass) {
        ui?.firstPass?.let {
            onFirstPass(it)
            calls.firstPassTold(it)
        }
    }
    val waits = questions?.questions.orEmpty().filter { it.state == Sdk.SidecarRunQuestionWaiting || it.state == Sdk.SidecarRunQuestionSending }
    val asked = requests?.requests.orEmpty()
    val runId = ui?.session?.runId.orEmpty()
    val deliveries = if (runId.isEmpty()) emptyList() else pages.deliveries.shown()?.deliveries.orEmpty().filter { it.runId == runId }
    // what waits for a decision that this device can't make is said, with where it can
    val elsewhere = thread?.waiting.orEmpty().mapNotNull { row -> row.part as? BotThreadApproval }.filter { part -> approvals.none { it.key == part.approvalId } && deliveries.none { it.key == part.approvalId } }
    val card = deadline?.card
    val hasCard = card != null && (0 < card.dueMillis || 0 < card.readyMillis || 0 < card.overdueMinutes || card.skeletonWorking)
    BotRunFrame(
        ui = ui, host = host, thread = thread, draft = draft,
        onDraft = {
            draft = it
            calls.setDraft(it.text)
        },
        routes = routes.withDetails { details = true }, actions = calls, links = rememberJobLinks(links, ui?.acts ?: BotRunActs(), calls::stopJob), disclosures = disclosures, indicator = botLeftOpenIndicator(pages.leftOpen.shown()), work = work,
        deadline = when {
            hasCard && deadline != null -> ({ folded -> BotRunDeadlineCard(deadline, calls, onOpen = { details = true }, folded) })
            thread?.running == true && card?.intent != null -> ({ folded -> BotRunIntentRow(card.intent, onOpen = { details = true }, folded) })
            else -> null
        },
        waiting = if (aside == null && waits.isEmpty() && asked.isEmpty() && approvals.isEmpty() && deliveries.isEmpty() && elsewhere.isEmpty()) null else {
            {
                approvals.forEach { approval -> BotApprovalCard(approval, onDecide = { calls.decide(approval, it) }) }
                deliveries.forEach { DeliveryCard(it, calls) }
                elsewhere.forEach { BotApprovalElsewhere(it) }
                BotStopAsking(thread?.stopAskingId.orEmpty(), onStop = calls::stopAskingAway)
                aside?.invoke()
                // the tiers' page stands over the session itself
                asked.filter { it.kind != Sdk.SidecarRunRequestModelTiers }.forEach { BotRunRequestCard(it, calls, openKey = routes.key, openBalance = routes.balance, openService = routes.service) }
                waits.forEach { BotRunQuestionCard(it, calls) }
            }
        },
    )
    if (ui?.compact != null) {
        BotCompactSheet(
            ui.compact, canStop = ui.canStop, stopCharged = ui.model?.stopCharged == true,
            onCompact = calls::compact, onStop = calls::stopCompact, onDismiss = calls::closeCompact,
        )
    }
    ui?.modelChange?.let { BotModelChangeSheet(it, onConfirm = calls::confirmModel, onDismiss = calls::cancelModel) }
    asked.firstOrNull { it.kind == Sdk.SidecarRunRequestModelTiers }?.let { request -> TiersOverAct(onNotNow = { calls.cancel(request.key) }) }
    asked.firstOrNull { it.key == calls.disclosing }?.let { BotDisclosureSheet(it, calls, onDismiss = { calls.disclosing = "" }) }
    calls.changing?.let { changed ->
        if (card?.runId == changed.runId) BotDueSheet(changed, onSet = { calls.setDue(changed, it) }, onDismiss = { calls.changing = null })
    }
    thread?.output?.let { output ->
        BotOutputSheet(output, onPart = { calls.readOutput(output.key, it) }, onDismiss = calls::closeOutput)
    }
    if (details) {
        val close = { details = false }
        if (ui?.session == null) {
            // a page that opens from the sheet takes its place
            fun leaving(open: (() -> Unit)?): (() -> Unit)? = open?.let { { close(); it() } }
            BotNextSessionSheet(
                ui?.next ?: BotRunNext(), onSingleAttempt = calls::setSingleAttempt,
                onFallback = leaving(routes.fallback), onNoFallback = { calls.setFallback("") },
                onAmplifiers = leaving(routes.amplifiers?.let { { it("") } }), onDismiss = close,
            )
        } else {
            BotRunDetailsSheet(ui.session, deadline, calls, onDismiss = close)
        }
    }
}
