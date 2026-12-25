package com.bringyour.network.ui.bot.agents

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.PendingActions
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.sidecarStateWords
import com.bringyour.network.sidecar.sidecarSurfaceShows
import com.bringyour.network.ui.bot.BotApprovalUnsent
import com.bringyour.network.ui.bot.review.ApprovalFilesRows
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.MediumOverlay
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground
import com.bringyour.network.ui.theme.TopBarTitleTextStyle
import kotlinx.coroutines.delay

/** The pages that show the agents, each told to the model while it shows. */
internal object BotAgentsPages {
    // T5 on its own, opened from T1's agent pill
    const val FEED = "feed"

    // T5 beside the run on a wide window
    const val PANE = "pane"

    // T8
    const val CARD = "card"
}

/** The time the pages tell their times against, told again every [BotAgentsSettings.clockTickMillis]. */
@Composable
internal fun rememberBotAgentsNow(settings: BotAgentsSettings): Long {
    val now by produceState(System.currentTimeMillis(), settings) {
        while (true) {
            delay(settings.clockTickMillis.coerceAtLeast(1_000))
            value = System.currentTimeMillis()
        }
    }
    return now
}

/**
 * T5 and T6 (DESIGN-UI T5, T6): the agents across the top, everything in
 * time order, and the chat, over [viewModel]. [onBack] is null in the pane
 * beside the run, which has no page of its own to leave. [onAgent] opens an
 * agent's card, with the element it was opened from.
 */
@Composable
internal fun BotAgentsFeedPage(
    viewModel: BotAgentsViewModel,
    page: String,
    onBack: (() -> Unit)?,
    onAgent: (name: String, from: String) -> Unit,
    modifier: Modifier = Modifier,
    openDelivery: ((String) -> Unit)? = null,
) {
    LifecycleResumeEffect(viewModel, page) {
        viewModel.show(page)
        onPauseOrDispose { viewModel.hide(page) }
    }
    BotAgentsFrame(
        ui = viewModel.model.ui,
        composer = viewModel.model.composer,
        actions = viewModel.actions,
        settings = viewModel.settings,
        nowMillis = rememberBotAgentsNow(viewModel.settings),
        onBack = onBack,
        onAgent = onAgent,
        openDelivery = openDelivery,
        modifier = modifier,
    )
}

/** T5 in its frame, drawn from state alone: a page with Back, or the pane beside the run. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BotAgentsFrame(
    ui: BotAgentsUi,
    composer: BotAgentsComposer,
    actions: BotAgentsActions,
    settings: BotAgentsSettings,
    nowMillis: Long,
    onBack: (() -> Unit)?,
    onAgent: (name: String, from: String) -> Unit,
    modifier: Modifier = Modifier,
    openDelivery: ((String) -> Unit)? = null,
) {
    if (onBack == null) {
        Column(modifier = modifier.fillMaxSize().background(PageBackground).imePadding()) {
            BotAgentsHeading(ui, actions, Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp))
            BotAgentsBody(ui, composer, actions, settings, nowMillis, onAgent, openDelivery)
        }
        return
    }
    Scaffold(
        modifier = modifier,
        containerColor = PageBackground,
        topBar = {
            CenterAlignedTopAppBar(
                title = { BotAgentsTitle(ui) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.focusRing(shape = CircleShape)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(id = R.string.back))
                    }
                },
                actions = { BotAgentsShowAll(ui, actions) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBackground),
            )
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize().imePadding()) {
            BotAgentsBody(ui, composer, actions, settings, nowMillis, onAgent, openDelivery)
        }
    }
}

@Composable
private fun BotAgentsTitle(ui: BotAgentsUi) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(id = R.string.bot_agents_title), style = TopBarTitleTextStyle)
        BotAgentsActiveLine(ui)
    }
}

// Q-UI-12's count: the agents not retired whose status is under the core's OfflineAfter
@Composable
private fun BotAgentsActiveLine(ui: BotAgentsUi) {
    if (ui.host == null && ui.roster is BotAgentsPart.Ready) {
        Text(
            pluralStringResource(id = R.plurals.bot_agents_active, count = ui.activeCount, ui.activeCount),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
        )
    }
}

// the pane's own heading, level with the run's pills
@Composable
private fun BotAgentsHeading(ui: BotAgentsUi, actions: BotAgentsActions, modifier: Modifier) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
            Text(stringResource(id = R.string.bot_agents_title), style = MaterialTheme.typography.titleMedium, color = TextOnBackground)
            BotAgentsActiveLine(ui)
        }
        BotAgentsShowAll(ui, actions)
    }
}

// Q-UI-12: the offline and retired agents, shown when asked
@Composable
private fun BotAgentsShowAll(ui: BotAgentsUi, actions: BotAgentsActions) {
    if (ui.host != null || ui.roster !is BotAgentsPart.Ready) return
    FilterChip(
        selected = ui.showAll,
        onClick = { actions.setShowAll(!ui.showAll) },
        label = { Text(stringResource(id = R.string.bot_agents_show_all), style = MaterialTheme.typography.labelMedium) },
        colors = FilterChipDefaults.filterChipColors(containerColor = PageBackground, labelColor = TextMuted, selectedLabelColor = TextOnBackground),
        modifier = Modifier.padding(end = 8.dp),
    )
}

@Composable
private fun BotAgentsBody(
    ui: BotAgentsUi,
    composer: BotAgentsComposer,
    actions: BotAgentsActions,
    settings: BotAgentsSettings,
    nowMillis: Long,
    onAgent: (name: String, from: String) -> Unit,
    openDelivery: ((String) -> Unit)?,
) {
    val host = ui.host
    if (host != null && !sidecarSurfaceShows(host)) {
        BotAgentsCentered {
            val words = sidecarStateWords(host)
            Text(stringResource(id = words.lineId), style = MaterialTheme.typography.bodyMedium, color = TextMuted)
            if (words.message.isNotBlank()) Text(words.message, style = MaterialTheme.typography.bodySmall, color = TextFaint)
        }
        return
    }
    when (ui.roster) {
        BotAgentsPart.Loading -> {
            BotAgentsCentered {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp, color = TextMuted)
            }
            return
        }
        BotAgentsPart.Failed -> {
            BotAgentsCentered {
                Text(stringResource(id = R.string.something_went_wrong), style = MaterialTheme.typography.bodyMedium, color = TextOnBackground)
                OutlinedButton(onClick = actions::retry) { Text(stringResource(id = R.string.retry)) }
            }
            return
        }
        is BotAgentsPart.Ready -> Unit
    }
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    val requester: (String) -> FocusRequester = { key -> requesters.getOrPut(key) { FocusRequester() } }
    val stripState = rememberLazyListState()
    val feedState = rememberLazyListState()
    val returning = ui.returnFocus
    LaunchedEffect(returning) {
        if (returning == null) return@LaunchedEffect
        // focus goes back to what opened the card, brought into view; gone, it stays where it is
        val inStrip = ui.strip.indexOfFirst { botAgentsChipKey(it.name) == returning }
        val inFeed = ui.feed.indexOfFirst { it.key == returning }
        if (0 <= inStrip) {
            // the strip is the list's first item, the feed's items after it
            feedState.scrollToItem(0)
            stripState.scrollToItem(inStrip)
        } else if (0 <= inFeed) {
            feedState.scrollToItem(inFeed + 1)
        }
        if (0 <= inStrip || 0 <= inFeed) {
            // laid out first: a frame for the list, one for the strip inside it
            repeat(2) { withFrameNanos { } }
            runCatching { requester(returning).requestFocus() }
        }
        actions.returnFocusTaken()
    }
    Column(modifier = Modifier.fillMaxSize()) {
        if (host != null) {
            // what the screen holds, under the host's words while the sidecar does not run
            Text(
                stringResource(id = sidecarStateWords(host).lineId),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (ui.liveFailed || ui.retiredFailed || ui.inbox is BotAgentsPart.Failed) {
            BotAgentsLine(
                text = stringResource(id = if (ui.liveFailed) R.string.bot_agents_live_unavailable else R.string.something_went_wrong),
                action = stringResource(id = R.string.retry),
                onAction = actions::retry,
            )
        }
        if (ui.approvalsUnread) {
            Text(
                stringResource(id = R.string.bot_agents_requests_unread),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        when (val notice = ui.notice) {
            null -> Unit
            is BotAgentsNotice.NotSent -> BotAgentsLine(
                text = if (notice.names.isEmpty()) {
                    stringResource(id = R.string.bot_agents_not_sent)
                } else {
                    stringResource(id = R.string.bot_agents_not_sent_to, notice.names.joinToString(", "))
                },
                action = stringResource(id = R.string.dismiss),
                onAction = actions::dismissNotice,
                color = Red,
            )
            BotAgentsNotice.DecideFailed -> BotAgentsLine(
                text = stringResource(id = R.string.bot_run_decide_failed),
                action = stringResource(id = R.string.dismiss),
                onAction = actions::dismissNotice,
                color = Red,
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            BotAgentsFeedList(ui, feedState, stripState, settings, nowMillis, requester, actions, onAgent, openDelivery)
        }
        BotAgentsComposerBar(composer, live = host == null, actions, settings)
    }
}

/** The key of an agent's place in the strip, which focus returns to. */
internal fun botAgentsChipKey(name: String): String = "chip:$name"

@Composable
private fun BotAgentsStrip(
    strip: List<BotAgent>,
    state: LazyListState,
    requester: (String) -> FocusRequester,
    onAgent: (name: String, from: String) -> Unit,
) {
    if (strip.isEmpty()) {
        Text(
            stringResource(id = R.string.bot_agents_none_active),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        return
    }
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth(),
        // each place's own 4 dp brings its avatar to the feed's 16 dp edge
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(strip, key = { it.name }) { agent ->
            val key = botAgentsChipKey(agent.name)
            val described = listOf(agent.name, stringResource(id = botAgentStateWords(agent)), agent.host)
                .filter { it.isNotEmpty() }
                .joinToString(", ")
            Column(
                modifier = Modifier
                    .widthIn(min = 64.dp, max = 96.dp)
                    .focusRequester(requester(key))
                    .focusRing(shape = RoundedCornerShape(12.dp))
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) { onAgent(agent.name, key) }
                    .semantics(mergeDescendants = true) { contentDescription = described }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BotAgentAvatar(agent.name, botAgentStateColor(agent), size = 40)
                Text(
                    agent.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextOnBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (agent.host.isNotEmpty()) {
                    Text(agent.host, style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * The active agents' strip and, after it, the feed in time order, newest
 * first, in one list in the readable column: the strip scrolls away as the
 * person reads back, which leaves the feed the room a short window has, and
 * an update that arrives while the list shows its top shows under the strip.
 */
@Composable
private fun BotAgentsFeedList(
    ui: BotAgentsUi,
    state: LazyListState,
    stripState: LazyListState,
    settings: BotAgentsSettings,
    nowMillis: Long,
    requester: (String) -> FocusRequester,
    actions: BotAgentsActions,
    onAgent: (name: String, from: String) -> Unit,
    openDelivery: ((String) -> Unit)?,
) {
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize().tabletReadableColumn(),
        contentPadding = PaddingValues(bottom = 8.dp),
    ) {
        item(key = STRIP_KEY) { BotAgentsStrip(ui.strip, stripState, requester, onAgent) }
        if (ui.feed.isEmpty()) {
            item(key = FEED_EMPTY_KEY) {
                Box(modifier = Modifier.fillParentMaxWidth().padding(horizontal = 16.dp, vertical = 48.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(id = R.string.bot_agents_feed_empty), style = MaterialTheme.typography.bodyMedium, color = TextMuted)
                }
            }
        }
        items(ui.feed, key = { it.key }) { item ->
            // an item names the agent it is about; tapping it opens that agent's card
            val agent = when (item) {
                is BotAgentsFeedItem.Status -> item.agent
                is BotAgentsFeedItem.Summary -> item.agent
                is BotAgentsFeedItem.Launch -> item.agent
                is BotAgentsFeedItem.Conversation -> item.from.takeIf { !item.fromPerson && it.isNotEmpty() }
                is BotAgentsFeedItem.Approval -> null
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(requester(item.key))
                    .focusRing()
                    .then(if (agent != null) Modifier.clickable(role = Role.Button) { onAgent(agent, item.key) } else Modifier)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                when (item) {
                    is BotAgentsFeedItem.Status -> BotFeedRow(
                        avatar = item.agent,
                        avatarColor = botStateColor(item.state),
                        name = item.agent,
                        host = item.host,
                        tag = stringResource(id = botStateWords(item.state)),
                        when_ = botAgentsAgo(item.atMillis, nowMillis),
                        body = item.activity,
                        settings = settings,
                    )
                    is BotAgentsFeedItem.Summary -> BotFeedRow(
                        avatar = item.agent,
                        avatarColor = TextFaint,
                        name = item.agent,
                        host = item.host,
                        tag = stringResource(id = R.string.bot_agents_summary_tag),
                        when_ = botAgentsAgo(item.atMillis, nowMillis),
                        body = item.text,
                        settings = settings,
                    )
                    is BotAgentsFeedItem.Launch -> BotFeedRow(
                        avatar = item.agent,
                        avatarColor = TextFaint,
                        name = item.agent,
                        host = item.host,
                        tag = stringResource(id = R.string.bot_agents_started_by, item.parent),
                        when_ = botAgentsAgo(item.atMillis, nowMillis),
                        body = item.task,
                        settings = settings,
                    )
                    is BotAgentsFeedItem.Approval -> BotApprovalItem(item, ui.deciding, settings, nowMillis, actions, openDelivery)
                    is BotAgentsFeedItem.Conversation -> BotConversationItem(item, settings, nowMillis)
                }
            }
        }
    }
}

// one item: the agent's avatar, its name with its harness tag, what kind of item, when, and its words
@Composable
private fun BotFeedRow(
    avatar: String,
    avatarColor: Color,
    name: String,
    host: String,
    tag: String,
    when_: String,
    body: String,
    settings: BotAgentsSettings,
    bodyColor: Color = TextOnBackground,
    me: Boolean = false,
    unverified: Boolean = false,
    icon: ImageVector? = null,
) {
    Row(verticalAlignment = Alignment.Top) {
        when {
            me -> BotMeAvatar()
            icon != null -> BotIconAvatar(icon, avatarColor)
            else -> BotAgentAvatar(avatar, avatarColor, size = 32)
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        name,
                        style = MaterialTheme.typography.labelLarge,
                        color = TextOnBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (host.isNotEmpty()) {
                        Spacer(Modifier.width(6.dp))
                        BotHostTag(host)
                    }
                    if (tag.isNotEmpty()) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            tag,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(when_, style = MaterialTheme.typography.labelSmall, color = TextFaint, maxLines = 1)
            }
            if (unverified) {
                Text(stringResource(id = R.string.bot_agents_unverified), style = MaterialTheme.typography.labelSmall, color = Amber)
            }
            if (body.isNotEmpty()) {
                Text(
                    body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = bodyColor,
                    maxLines = settings.bodyMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun BotConversationItem(item: BotAgentsFeedItem.Conversation, settings: BotAgentsSettings, nowMillis: Long) {
    val you = stringResource(id = R.string.bot_agents_you)
    val from = if (item.fromPerson) you else item.from
    val to = when {
        item.toAll -> stringResource(id = R.string.bot_agents_all_agents)
        item.to.isEmpty() -> you
        else -> item.to.joinToString(", ")
    }
    val goesTo = stringResource(id = R.string.bot_agents_goes_to, to)
    BotFeedRow(
        avatar = item.from,
        avatarColor = TextFaint,
        name = from,
        host = "",
        tag = if (item.closed) "$goesTo · ${stringResource(id = R.string.bot_agents_closed)}" else goesTo,
        when_ = botAgentsAgo(item.atMillis, nowMillis),
        body = if (item.withheld) stringResource(id = R.string.bot_agents_message_withheld) else item.body,
        settings = settings,
        bodyColor = if (item.withheld) TextMuted else TextOnBackground,
        me = item.fromPerson,
        unverified = !item.fromVerified,
    )
    if (item.replies.isNotEmpty() || 0 < item.moreReplies) {
        Column(
            modifier = Modifier.padding(start = 42.dp, top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (reply in item.replies) {
                Row {
                    Text(
                        if (reply.fromPerson) you else reply.from,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 140.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (reply.withheld) stringResource(id = R.string.bot_agents_message_withheld) else reply.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (reply.withheld) TextMuted else TextOnBackground,
                        maxLines = settings.replyMaxLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (0 < item.moreReplies) {
                Text(
                    pluralStringResource(id = R.plurals.bot_agents_more_replies, count = item.moreReplies, item.moreReplies),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
            }
        }
    }
}

// a request waiting for the person: the action as the core built it, and the decisions this device may make
@Composable
private fun BotApprovalItem(
    item: BotAgentsFeedItem.Approval,
    deciding: Set<String>,
    settings: BotAgentsSettings,
    nowMillis: Long,
    actions: BotAgentsActions,
    openDelivery: ((String) -> Unit)?,
) {
    val approval = item.approval
    val review = approval.review
    val busy = approval.approvalId in deciding
    if (review != null) {
        // The ordinary feed row elides long text. A delivery must show the complete render.
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.delivery_review_failed), style = MaterialTheme.typography.titleMedium)
            Text(approval.text, style = MaterialTheme.typography.bodyMedium, color = TextOnBackground)
            if (DECISION_APPROVE in approval.decisions) {
                OutlinedButton(enabled = !busy, onClick = { actions.decideDelivery(approval.approvalId, review, true) }) {
                    Text(stringResource(R.string.delivery_review_send_anyway))
                }
            }
            if (DECISION_DENY in approval.decisions) {
                TextButton(enabled = !busy, onClick = { actions.decideDelivery(approval.approvalId, review, false) }) {
                    Text(stringResource(R.string.delivery_review_dont_send))
                }
            }
            if (approval.answerUnsent) BotApprovalUnsent()
            if (openDelivery != null) {
                TextButton(enabled = !busy, onClick = { openDelivery(review.run) }) {
                    Text(stringResource(R.string.delivery_review_open))
                }
            }
            if (busy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TextMuted)
        }
        return
    }
    BotFeedRow(
        avatar = "",
        avatarColor = Amber,
        name = approval.action.ifEmpty { stringResource(id = R.string.bot_agents_needs_approval) },
        host = "",
        tag = if (approval.action.isEmpty()) "" else stringResource(id = R.string.bot_agents_needs_approval),
        when_ = botAgentsAgo(item.atMillis, nowMillis),
        // the row shortens a long text, and a message's files are approved only where each was shown whole
        body = if (approval.files == null) approval.text else "",
        settings = settings,
        // the sdk does not say which agent asks (AN-106), so no agent's avatar
        icon = Icons.Outlined.PendingActions,
    )
    approval.files?.let { files ->
        Column(Modifier.padding(start = 42.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(approval.text, style = MaterialTheme.typography.bodyMedium, color = TextOnBackground)
            if (!approval.answerUnsent) ApprovalFilesRows(files)
        }
    }
    Row(
        modifier = Modifier.padding(start = 42.dp, top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (DECISION_APPROVE in approval.decisions) {
            OutlinedButton(enabled = !busy && approval.files?.allShown != false, onClick = { actions.decide(approval.approvalId, approve = true) }) {
                Text(stringResource(id = R.string.bot_run_approve))
            }
        }
        if (DECISION_DENY in approval.decisions) {
            TextButton(enabled = !busy, onClick = { actions.decide(approval.approvalId, approve = false) }) {
                Text(stringResource(id = R.string.bot_run_deny), color = TextMuted)
            }
        }
        if (approval.answerUnsent) BotApprovalUnsent()
        if (busy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TextMuted)
    }
}

/** T6: the picker over the input while an @word is typed, the label of who receives it, the input and Send. */
@Composable
private fun BotAgentsComposerBar(composer: BotAgentsComposer, live: Boolean, actions: BotAgentsActions, settings: BotAgentsSettings) {
    var field by remember { mutableStateOf(TextFieldValue(composer.draft, TextRange(composer.cursor))) }
    if (field.text != composer.draft) {
        // the model changed the words (a mention chosen, a message sent): the cursor goes where it says
        field = TextFieldValue(composer.draft, TextRange(composer.cursor.coerceIn(0, composer.draft.length)))
    }
    Column(modifier = Modifier.fillMaxWidth().tabletReadableColumn()) {
        val picker = composer.picker
        if (!picker.isNullOrEmpty()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = settings.pickerMaxHeightDp.dp)
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MainTintedBackgroundBase)
                    .border(1.dp, MainBorderBase, RoundedCornerShape(12.dp)),
            ) {
                items(picker, key = { choice -> (choice as? BotMentionChoice.Agent)?.agent?.name ?: MENTION_EVERYONE }) { choice ->
                    BotMentionRow(choice) { actions.choose(choice) }
                }
            }
        }
        val recipients = composer.recipients
        val label = when (recipients) {
            BotAgentsRecipients.All -> stringResource(id = R.string.bot_agents_goes_to, stringResource(id = R.string.bot_agents_all_agents))
            is BotAgentsRecipients.Named -> stringResource(id = R.string.bot_agents_goes_to, recipients.names.joinToString(", "))
            is BotAgentsRecipients.Unknown -> stringResource(
                id = R.string.bot_agents_to_unknown,
                recipients.names.joinToString(", ") { "@$it" },
            )
        }
        if (composer.tooLong) {
            Text(
                stringResource(id = R.string.bot_agents_too_long),
                style = MaterialTheme.typography.labelSmall,
                color = Red,
                modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            // who receives it, always beside the input (Q-UI-14)
            Box(modifier = Modifier.heightIn(min = 48.dp).widthIn(max = 120.dp).padding(end = 8.dp), contentAlignment = Alignment.CenterStart) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (recipients is BotAgentsRecipients.Unknown || composer.tooLong) Red else BlueMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            BasicTextField(
                value = field,
                onValueChange = {
                    field = it
                    actions.editDraft(it.text, it.selection.end)
                },
                enabled = !composer.sending,
                maxLines = settings.composerMaxLines,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextOnBackground),
                cursorBrush = SolidColor(BlueMedium),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MainTintedBackgroundBase)
                    .border(1.dp, MainBorderBase, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                decorationBox = { inner ->
                    Box {
                        if (field.text.isEmpty()) {
                            Text(stringResource(id = R.string.bot_agents_compose_hint), style = MaterialTheme.typography.bodyMedium, color = TextFaint)
                        }
                        inner()
                    }
                },
            )
            // nothing goes while the sidecar does not run: what was written waits
            val canSend = live && composer.canSend
            IconButton(enabled = canSend, onClick = actions::send) {
                if (composer.sending) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TextMuted)
                } else {
                    Icon(
                        Icons.Filled.ArrowUpward,
                        contentDescription = stringResource(id = R.string.send),
                        tint = if (canSend) BlueMedium else TextFaint,
                    )
                }
            }
        }
    }
}

@Composable
private fun BotMentionRow(choice: BotMentionChoice, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (choice) {
            is BotMentionChoice.Agent -> {
                val agent = choice.agent
                BotAgentAvatar(agent.name, botAgentStateColor(agent), size = 28)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("@${agent.name}", style = MaterialTheme.typography.labelLarge, color = TextOnBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val about = listOf(stringResource(id = botAgentStateWords(agent)), agent.host, agent.task).filter { it.isNotEmpty() }
                    Text(about.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            BotMentionChoice.Everyone -> {
                Box(
                    modifier = Modifier.size(28.dp).clip(CircleShape).background(MediumOverlay),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("@", style = MaterialTheme.typography.labelMedium, color = TextOnBackground)
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(MENTION_EVERYONE, style = MaterialTheme.typography.labelLarge, color = TextOnBackground)
                    Text(stringResource(id = R.string.bot_agents_all_agents), style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
            }
        }
    }
}

/** An agent's avatar: its initials in a circle, with its state's dot. */
@Composable
internal fun BotAgentAvatar(name: String, dot: Color, size: Int) {
    Box(modifier = Modifier.size(size.dp)) {
        Box(
            modifier = Modifier.size(size.dp).clip(CircleShape).background(MediumOverlay),
            contentAlignment = Alignment.Center,
        ) {
            Text(botAgentInitials(name), style = MaterialTheme.typography.labelMedium, color = TextOnBackground, maxLines = 1)
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size((size / 4).coerceAtLeast(8).dp)
                .clip(CircleShape)
                .background(dot)
                .border(1.dp, PageBackground, CircleShape),
        )
    }
}

// an item no agent's avatar stands for, as an approval waiting
@Composable
private fun BotIconAvatar(icon: ImageVector, tint: Color) {
    Box(
        modifier = Modifier.size(32.dp).clip(CircleShape).background(tint.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun BotMeAvatar() {
    Box(
        modifier = Modifier.size(32.dp).clip(CircleShape).background(BlueMedium.copy(alpha = 0.3f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Person, contentDescription = null, tint = TextOnBackground, modifier = Modifier.size(18.dp))
    }
}

/** The tag of the device or client name an agent runs on. */
@Composable
internal fun BotHostTag(host: String) {
    Text(
        host,
        style = MaterialTheme.typography.labelSmall,
        color = TextMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .widthIn(max = 120.dp)
            .border(1.dp, MainBorderBase, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
private fun BotAgentsLine(text: String, action: String, onAction: () -> Unit, color: Color = TextMuted) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = Modifier.weight(1f))
        TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
internal fun BotAgentsCentered(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        content()
    }
}

/** When, against [nowMillis], in the platform's words: "2 min. ago". */
internal fun botAgentsAgo(atMillis: Long, nowMillis: Long): String =
    DateUtils.getRelativeTimeSpanString(
        atMillis.coerceAtMost(nowMillis),
        nowMillis,
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()

/** An agent's state in words: retired, or the state its status wrote. */
@StringRes
internal fun botAgentStateWords(agent: BotAgent): Int =
    if (agent.retired) R.string.bot_agent_retired else botStateWords(agent.state)

@StringRes
internal fun botStateWords(state: BotAgentState): Int = when (state) {
    BotAgentState.WORKING -> R.string.bot_agent_status_working
    BotAgentState.WAITING -> R.string.bot_agent_status_waiting
    BotAgentState.IDLE -> R.string.bot_agent_status_idle
    BotAgentState.BLOCKED -> R.string.bot_agent_status_blocked
    BotAgentState.OFFLINE -> R.string.bot_agent_status_offline
    BotAgentState.UNKNOWN -> R.string.bot_agent_status_unknown
}

internal fun botAgentStateColor(agent: BotAgent): Color = if (agent.retired) TextFaint else botStateColor(agent.state)

// the dot beside the word, never alone: every state has its word
internal fun botStateColor(state: BotAgentState): Color = when (state) {
    BotAgentState.WORKING -> Green
    BotAgentState.WAITING -> Amber
    BotAgentState.IDLE -> BlueMedium
    BotAgentState.BLOCKED -> Red
    BotAgentState.OFFLINE, BotAgentState.UNKNOWN -> TextFaint
}

private const val DECISION_APPROVE = "approve"
private const val DECISION_DENY = "deny"

// T6's row for every agent
private const val MENTION_EVERYONE = "@all"

// the feed list's own items, apart from its updates' keys, which each hold a colon
private const val STRIP_KEY = "strip"
private const val FEED_EMPTY_KEY = "feed-empty"
