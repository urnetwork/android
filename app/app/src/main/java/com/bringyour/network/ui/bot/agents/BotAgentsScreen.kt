package com.bringyour.network.ui.bot.agents

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.ui.bot.BotComposer
import com.bringyour.network.ui.bot.review.DeliveriesActions
import com.bringyour.network.ui.bot.review.DeliveriesUi
import com.bringyour.network.ui.bot.review.deliveries
import com.bringyour.network.ui.bot.takesMessage
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitDotMark
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitFilters
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitStaleLine
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.kitCardColor
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageHostAction
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageStale
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.text
import com.bringyour.network.ui.kit.writtenText
import com.bringyour.network.ui.settings.toconfirm.SettingsToConfirmPlace
import com.bringyour.network.ui.settings.toconfirm.settingsToConfirmRow
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import kotlinx.coroutines.delay

/**
 * T5 with T6 in its foot (DESIGN-UI T5, T6) over [viewModel]: what waits for
 * the person's approval, the agents, what they did and said newest first, and
 * the message to them. [onBack] is null where it is the pane beside the run.
 */
@Composable
internal fun BotAgentsPage(
    viewModel: BotAgentsViewModel,
    onBack: (() -> Unit)?,
    onAgent: (name: String) -> Unit,
    onOpenRun: (runId: String) -> Unit,
    onSettingsToConfirm: () -> Unit,
) {
    val ui = viewModel.feed.shown()
    val host by viewModel.host.collectAsStateWithLifecycle()
    val now = rememberMinute()
    val approvals = viewModel.approvals.shown()
    val actions = viewModel.actions
    val holder = viewModel.feed.holder
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(ui?.composer.field()) }
    var draftVersion by rememberSaveable { mutableLongStateOf(ui?.composer?.draftVersion ?: 0) }
    // a new controller is told again what the page holds
    LaunchedEffect(holder) {
        if (query.text.isNotEmpty()) actions.setQuery(query.text)
        if (draft.text.isNotEmpty()) actions.setDraft(draft.text, draft.selection.end)
    }
    // the controller changed the draft: a mention chosen, a message sent, an agent to write to
    val composer = ui?.composer
    LaunchedEffect(composer?.draftVersion) {
        if (composer != null && composer.draftVersion != draftVersion) {
            // the count of a controller that opened anew starts again
            if (draftVersion < composer.draftVersion) draft = composer.field()
            draftVersion = composer.draftVersion
        }
    }
    BotAgentsFrame(
        ui = ui,
        approvals = approvals,
        deliveries = viewModel.deliveries.shown(),
        host = host.takeIf { ui == null },
        query = query,
        draft = draft,
        nowMillis = now,
        actions = actions,
        onQuery = {
            query = it
            actions.setQuery(it.text)
        },
        onDraft = {
            draft = it
            actions.setDraft(it.text, it.selection.end)
        },
        onBack = onBack,
        onAgent = onAgent,
        onOpenRun = onOpenRun,
        toConfirm = settingsToConfirmRow(SettingsToConfirmPlace.NeedsYou, onSettingsToConfirm),
    )
    ui?.open?.let { BotThreadSheet(it, KitShown(KitBody.Content), now, actions::closeItem, actions::retry) }
}

private fun BotFeedComposer?.field(): TextFieldValue =
    if (this == null) TextFieldValue() else TextFieldValue(draft, TextRange(draftCursor.coerceIn(0, draft.length)))

/** The clock the times are drawn against, once a minute. */
@Composable
internal fun rememberMinute(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(MINUTE_MILLIS - System.currentTimeMillis() % MINUTE_MILLIS)
            value = System.currentTimeMillis()
        }
    }
    return now
}

private const val MINUTE_MILLIS = 60_000L

/** T5 drawn from state alone. */
@Composable
internal fun BotAgentsFrame(
    ui: BotAgentsUi?,
    approvals: BotApprovalsUi?,
    deliveries: DeliveriesUi?,
    host: SidecarHostState?,
    query: TextFieldValue,
    draft: TextFieldValue,
    nowMillis: Long,
    actions: BotAgentsActions,
    onQuery: (TextFieldValue) -> Unit,
    onDraft: (TextFieldValue) -> Unit,
    onBack: (() -> Unit)?,
    onAgent: (String) -> Unit,
    onOpenRun: (String) -> Unit,
    // the way to the settings that a removed device left open, null for none
    toConfirm: (@Composable () -> Unit)? = null,
) {
    val words = KitReadWords(
        empty = stringResource(R.string.bot_agents_feed_empty),
        failed = stringResource(R.string.something_went_wrong),
        unavailable = stringResource(if (host != null) sidecarStateWords(host).lineId else R.string.sidecar_state_unavailable),
        notAllowed = stringResource(R.string.sidecar_state_unavailable),
        stale = ui?.let { pageStale(it.shown, it.updatedAtMillis) },
        unavailableAction = host?.let { pageHostAction(it) },
    )
    val shown = if (host != null) pageReadOf(host).shown else ui?.shown ?: KitShown(KitBody.Skeleton)
    val content = ui?.takeIf { host == null }
    val requestsUnread = stringResource(R.string.bot_agents_requests_unread)
    val searchLabel = stringResource(R.string.bot_agents_search)
    val noMatch = stringResource(R.string.bot_agents_no_match)
    val waiting = remember(actions, onOpenRun) {
        object : DeliveriesActions {
            override fun send(key: String, revision: Long) = actions.send(key, revision)
            override fun refuse(key: String, revision: Long) = actions.refuse(key, revision)
            override fun openRun(runId: String) = onOpenRun(runId)
        }
    }
    KitScreen(
        title = stringResource(R.string.bot_feed_title),
        onBack = onBack,
        foot = if (content == null || !takesMessage(shown.body) && draft.text.isEmpty()) null else {
            { BotAgentsComposer(content.composer, takesMessage(shown.body), draft, onDraft, actions) }
        },
    ) {
        KitWindowList(
            window = content?.window.takeIf { shown.body == KitBody.Content } ?: KitWindow(emptyList(), KitNewest.First),
            failed = stringResource(R.string.something_went_wrong),
            onOlder = actions::loadOlder,
            onNewer = actions::loadNewer,
            onFollowing = actions::setAtNewest,
            head = {
                if (toConfirm != null) block("settings-to-confirm") { toConfirm() }
                if (content != null) {
                    if (approvals?.unread == true) note(requestsUnread, key = "approvals:unread")
                    approvals?.approvals?.forEach { approval ->
                        block("approval:${approval.key}") {
                            BotApprovalCard(approval, onDecide = { actions.decide(approval, it) })
                        }
                    }
                    if (deliveries != null) deliveries(deliveries, waiting)
                    // the requests couldn't be read, which is not that there are none
                    if (approvals?.shown?.body == KitBody.Failed) {
                        block("approvals:failed") { BotApprovalsFailed(actions::retryApprovals) }
                    }
                    // where nothing could be read, the feed's one message and its Retry stand for both
                    if (shown.body != KitBody.Failed || content.agentsShown.body != KitBody.Failed) {
                        block("agents") { BotAgentsStrip(content, actions, onAgent) }
                    }
                    if (content.liveEnded) {
                        block("live") { KitStaleLine(stringResource(R.string.bot_agents_live_unavailable)) }
                    }
                    if (SMALL_COUNT < content.itemCount) {
                        block("search") { KitSearch(query, onQuery, searchLabel) }
                        if (1 < content.hosts.size) {
                            block("hosts") {
                                KitFilters(
                                    content.hosts.map { KitOption(it.name, kitFacts(it.name, kitCount(it.count)).orEmpty()) },
                                    setOf(content.hostName),
                                    onToggle = { actions.setHost(if (it == content.hostName) "" else it) },
                                )
                            }
                        }
                    }
                    if (shown.body == KitBody.Content && content.window.rows.isEmpty() && (content.query.isNotEmpty() || content.hostName.isNotEmpty())) {
                        block("no-match") { KitMessage(noMatch) }
                    }
                }
                read(shown, words, onRetry = actions::retry, skeletonRows = 5) {}
            },
        ) { item -> BotFeedRow(item, nowMillis, actions, onAgent) }
    }
}

// the design's small size: a feed of this many has no search and no filters
private const val SMALL_COUNT = 12

@Composable
private fun BotApprovalsFailed(onRetry: () -> Unit) {
    KitStaleLine(
        kitFacts(stringResource(R.string.settings_pending_approvals), stringResource(R.string.something_went_wrong)).orEmpty(),
        onRetry = onRetry,
    )
}

/** The agents, those that need someone first, each with its state and where it runs; a tap opens it (T8). */
@Composable
private fun BotAgentsStrip(ui: BotAgentsUi, actions: BotAgentsActions, onAgent: (String) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                // one that the read did not name is counted
                kitFacts(
                    when {
                        ui.agentsShown.body != KitBody.Content && ui.agentsShown.body != KitBody.Empty -> null
                        ui.activeCount == 0 -> stringResource(R.string.bot_agents_none_active)
                        else -> pluralStringResource(R.plurals.bot_agents_active, ui.activeCount, ui.activeCount)
                    },
                    "+${kitCount(ui.unlistedCount)}".takeIf { 0 < ui.unlistedCount },
                ).orEmpty(),
                style = KitType.detail,
                color = TextMuted,
                modifier = Modifier.weight(1f),
            )
            // with those that are offline or retired
            KitFilters(
                listOf(KitOption(SHOW_ALL, stringResource(R.string.bot_agents_show_all))),
                if (ui.showAll) setOf(SHOW_ALL) else emptySet(),
                onToggle = { actions.setShowAll(!ui.showAll) },
                modifier = Modifier.width(IntrinsicSize.Max),
            )
        }
        when (ui.agentsShown.body) {
            KitBody.Content, KitBody.Empty -> if (ui.agents.rows.isNotEmpty()) BotAgentsRow(ui.agents, actions, onAgent)
            KitBody.Skeleton -> KitSkeleton(1)
            else -> KitMessage(
                stringResource(if (ui.agentsShown.body == KitBody.Failed) R.string.something_went_wrong else R.string.sidecar_state_unavailable),
                action = if (ui.agentsShown.retry) KitAction(stringResource(R.string.retry), onClick = actions::retry) else null,
                inCard = true,
            )
        }
        if (ui.retiredFailed) KitStaleLine(stringResource(R.string.something_went_wrong), onRetry = actions::retry)
    }
}

private const val SHOW_ALL = "all"

@Composable
private fun BotAgentsRow(agents: KitWindow<BotAgent>, actions: BotAgentsActions, onAgent: (String) -> Unit) {
    val list = rememberLazyListState()
    val atStart by remember(list) { derivedStateOf { !list.canScrollBackward } }
    LaunchedEffect(atStart) { actions.setAgentsAtStart(atStart) }
    val count by rememberUpdatedState(agents.rows.size)
    val nearStart by remember(list) { derivedStateOf { list.firstVisibleItemIndex < NEAR_COUNT } }
    val nearEnd by remember(list) {
        derivedStateOf { count - NEAR_COUNT <= (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) }
    }
    LaunchedEffect(nearEnd, agents.after, count) { if (nearEnd && agents.after == KitMore.Ready) actions.loadMoreAgents() }
    LaunchedEffect(nearStart, agents.before, count) { if (nearStart && agents.before == KitMore.Ready) actions.loadPreviousAgents() }
    LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        items(agents.rows, key = { it.key }) { agent ->
            Row(
                Modifier
                    .focusRing(KitShape.group)
                    .clip(KitShape.group)
                    .background(kitCardColor())
                    .clickable(role = Role.Button) { onAgent(agent.key) }
                    .heightIn(min = KitSpace.row)
                    .padding(horizontal = KitSpace.m, vertical = KitSpace.s),
                horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KitDotMark(botAgentDot(agent.state, agent.retired, agent.stopped))
                Column {
                    Text(agent.key, style = KitType.body, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        kitFacts(stringResource(botAgentStateWords(agent.state, agent.retired, agent.stopped)), agent.hostName).orEmpty(),
                        style = KitType.detail,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// the agents from which the next ones are asked for
private const val NEAR_COUNT = 5

/** One thing that happened: who, what, and when. A thread opens whole; anything else opens its agent (T8). */
@Composable
private fun BotFeedRow(item: BotFeedItem, nowMillis: Long, actions: BotAgentsActions, onAgent: (String) -> Unit) {
    val isThread = item.kind == "thread"
    KitRow(
        title = if (item.person) stringResource(R.string.bot_agents_you) else item.agentName,
        supporting = botFeedText(item),
        supportingLines = FEED_LINES,
        end = KitEnd.Value(pageTime(item.atMillis, nowMillis)),
        onClick = { if (isThread) actions.openItem(item.key) else onAgent(item.agentName) },
    )
}

// what is longer is whole in its thread or on its agent's page
private const val FEED_LINES = 6

/** An item's facts, then its words, then the newest reply to it. */
@Composable
private fun botFeedText(item: BotFeedItem): String {
    val facts = when (item.kind) {
        "status" -> kitFacts(stringResource(botAgentStateWords(item.state, false)), item.hostName, unverified(item.verified))
        "summary" -> kitFacts(stringResource(R.string.bot_agents_summary_tag), item.hostName, unverified(item.verified))
        "launch" -> kitFacts(stringResource(R.string.bot_agents_started_by, item.parentName), item.hostName, unverified(item.verified))
        else -> botThreadFacts(item)
    }
    val reply = item.replies.lastOrNull()?.let { "${botSender(it)}: ${botMessage(it.text, it.withheld)}" }
    val more = (item.replyCount - 1).takeIf { 0 < it }?.let { pluralStringResource(R.plurals.bot_agents_more_replies, it, it) }
    return withoutEmptyLines(listOfNotNull(facts, botMessage(item.text, item.withheld).ifEmpty { null }, reply, more).joinToString("\n"))
}

/** [text] without its empty lines: where one were the last to be shown, the "…" of a cut text would stand alone on it. */
internal fun withoutEmptyLines(text: String): String = text.replace(EMPTY_LINES, "\n")

private val EMPTY_LINES = Regex("\\n[\\s\\p{Z}]+")

/** Whom a thread is to, and what to know of it. */
@Composable
private fun botThreadFacts(item: BotFeedItem): String? {
    val to = when {
        item.toNames.isNotEmpty() -> item.toNames.joinToString(", ")
        item.person -> stringResource(R.string.bot_agents_all_agents)
        else -> stringResource(R.string.bot_agents_you)
    }
    return kitFacts(
        stringResource(R.string.bot_agents_goes_to, to),
        stringResource(R.string.bot_agents_closed).takeIf { item.closed },
        unverified(item.verified),
    )
}

@Composable
private fun unverified(verified: Boolean): String? = if (verified) null else stringResource(R.string.bot_agents_unverified)

@Composable
private fun botSender(reply: BotFeedReply): String = if (reply.person) stringResource(R.string.bot_agents_you) else reply.agentName

@Composable
private fun botMessage(text: String, withheld: Boolean): String =
    if (withheld) stringResource(R.string.bot_agents_message_withheld) else text

/** A thread, whole: its first message and the replies to it. */
@Composable
internal fun BotThreadSheet(item: BotFeedItem?, shown: KitShown, nowMillis: Long, onDismiss: () -> Unit, onRetry: () -> Unit) {
    KitSheet(title = stringResource(R.string.bot_agent_thread), onDismiss = onDismiss) {
        if (item != null) {
            botThreadFacts(item)?.let { KitNote(it) }
            BotThreadMessage(
                sender = if (item.person) stringResource(R.string.bot_agents_you) else item.agentName,
                verified = item.verified,
                atMillis = item.atMillis,
                text = botMessage(item.text, item.withheld),
                nowMillis = nowMillis,
            )
            // the replies between the first message and these are not read here
            (item.replyCount - item.replies.size).takeIf { 0 < it }
                ?.let { KitNote(pluralStringResource(R.plurals.bot_agents_more_replies, it, it)) }
            item.replies.forEach {
                BotThreadMessage(botSender(it), it.verified, it.atMillis, botMessage(it.text, it.withheld), nowMillis)
            }
        } else {
            when (shown.body) {
                KitBody.Skeleton -> KitSkeleton(3)
                KitBody.Empty -> KitMessage(stringResource(R.string.bot_agent_no_threads))
                else -> KitMessage(
                    stringResource(if (shown.body == KitBody.Failed) R.string.something_went_wrong else R.string.sidecar_state_unavailable),
                    action = if (shown.retry) KitAction(stringResource(R.string.retry), onClick = onRetry) else null,
                )
            }
        }
    }
}

@Composable
private fun BotThreadMessage(sender: String, verified: Boolean, atMillis: Long, text: String, nowMillis: Long) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
        Text(kitFacts(sender, unverified(verified), pageTime(atMillis, nowMillis)).orEmpty(), style = KitType.detail, color = TextMuted)
        SelectionContainer { Text(text, style = KitType.body.merge(writtenText), color = TextPrimary) }
    }
}

/** T6: the agents a typed mention may mean, whom the message goes to, and the message. */
@Composable
private fun BotAgentsComposer(
    composer: BotFeedComposer, takesMessage: Boolean, draft: TextFieldValue, onDraft: (TextFieldValue) -> Unit, actions: BotAgentsActions,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        composer.mentions?.let { mentions ->
            if (mentions.isNotEmpty() || composer.mentionAll) {
                KitGroup(Modifier.heightIn(max = KitSpace.row * MENTIONS_SHOWN).verticalScroll(rememberScrollState())) {
                    mentions.forEach { agent ->
                        KitRow(
                            title = "@${agent.key}",
                            supporting = kitFacts(stringResource(botAgentStateWords(agent.state, agent.retired, agent.stopped)), agent.hostName, agent.task),
                            supportingLines = 1,
                            onClick = { actions.chooseMention(agent.key) },
                        )
                    }
                    if (composer.mentionAll) {
                        KitRow(title = MENTION_ALL, supporting = stringResource(R.string.bot_agents_all_agents), onClick = { actions.chooseMention("") })
                    }
                }
            }
        }
        botSendOutcome(composer)?.let { KitStaleLine(it) }
        val refused = composer.tooLong || composer.recipients == "unknown" || composer.recipients == "offline"
        Text(
            // who receives it, always over the field (Q-UI-14)
            if (composer.tooLong) stringResource(R.string.bot_agents_too_long) else botRecipients(composer),
            style = KitType.detail,
            color = if (refused) KitTone.Danger.text else TextMuted,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        BotComposer(
            value = draft,
            onChange = onDraft,
            placeholder = stringResource(R.string.bot_agents_compose_hint),
            canSend = composer.canSend,
            sending = composer.sending,
            onSend = actions::send,
            enabled = takesMessage,
        )
    }
}

// more scroll
private const val MENTIONS_SHOWN = 4

// T6's word for every agent
private const val MENTION_ALL = "@all"

@Composable
private fun botRecipients(composer: BotFeedComposer): String {
    val names = composer.names.joinToString(", ")
    return when (composer.recipients) {
        "all" -> stringResource(R.string.bot_agents_goes_to, stringResource(R.string.bot_agents_all_agents))
        "named" -> stringResource(R.string.bot_agents_goes_to, names)
        "offline" -> kitFacts(names, stringResource(R.string.bot_agent_status_offline)).orEmpty()
        else -> stringResource(R.string.bot_agents_to_unknown, composer.names.joinToString(", ") { "@$it" })
    }
}

/** What came of the last message where it did not simply go; null where it did. */
@Composable
private fun botSendOutcome(composer: BotFeedComposer): String? = when (composer.outcome) {
    "" -> null
    "unsure" -> stringResource(R.string.bot_agents_send_unsure)
    else -> if (composer.outcomeNames.isEmpty()) {
        stringResource(R.string.bot_agents_not_sent)
    } else {
        stringResource(R.string.bot_agents_not_sent_to, composer.outcomeNames.joinToString(", "))
    }
}

/** An agent's state in words, by its SidecarAgentState* id. One that was [stopped] says that in its place. */
@StringRes
internal fun botAgentStateWords(state: String, retired: Boolean, stopped: Boolean = false): Int = when {
    retired -> R.string.bot_agent_retired
    stopped -> R.string.bot_run_stopped
    state == "working" -> R.string.bot_agent_status_working
    state == "waiting" -> R.string.bot_agent_status_waiting
    state == "idle" -> R.string.bot_agent_status_idle
    state == "blocked" -> R.string.bot_agent_status_blocked
    state == "offline" -> R.string.bot_agent_status_offline
    else -> R.string.bot_agent_status_unknown
}

/** The mark beside the word, never alone. */
internal fun botAgentDot(state: String, retired: Boolean, stopped: Boolean = false): KitDot = when {
    retired || stopped -> KitDot.Idle
    state == "working" -> KitDot.Working
    state == "waiting" -> KitDot.Waiting
    state == "blocked" -> KitDot.Caution
    state == "offline" -> KitDot.Offline
    else -> KitDot.Idle
}
