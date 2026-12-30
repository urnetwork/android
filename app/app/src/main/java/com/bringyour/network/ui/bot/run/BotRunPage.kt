package com.bringyour.network.ui.bot.run

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.BotComposer
import com.bringyour.network.ui.bot.models.NoModelWayRow
import com.bringyour.network.ui.bot.models.NoModelWayUi
import com.bringyour.network.ui.bot.models.noModel
import com.bringyour.network.ui.bot.programs.count
import com.bringyour.network.ui.bot.takesMessage
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitFrame
import com.bringyour.network.ui.kit.KitMenuButton
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitReadWords
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitStaleLine
import com.bringyour.network.ui.kit.KitSurface
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.KitWindowList
import com.bringyour.network.ui.kit.KitWindowState
import com.bringyour.network.ui.kit.LocalKitCardRoom
import com.bringyour.network.ui.kit.aboveKeyboard
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMark
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.rememberKitWindowState
import com.bringyour.network.ui.settings.privacy.erase.RecordEraseRoute
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk

/** Where T1's head leads, each null where there is no such page. */
@Immutable
internal class BotRunRoutes(
    val sessions: (() -> Unit)? = null,
    val harnesses: (() -> Unit)? = null,
    val models: (() -> Unit)? = null,
    val agents: (() -> Unit)? = null,
    val balance: (() -> Unit)? = null,
    val programs: (() -> Unit)? = null,
    val leftOpen: (() -> Unit)? = null,
    // the folders of sessions whose work isn't saved (T85)
    val unsavedWork: (() -> Unit)? = null,
    // what a session's agent has beside its model (T31), of "" the default's
    val amplifiers: ((agentId: String) -> Unit)? = null,
    // another model for where the next session's own fails
    val fallback: (() -> Unit)? = null,
    // the run's details: its strength, what was cut and its hosts, and before there is a run what the next one starts with
    val details: (() -> Unit)? = null,
    // the page of one of the person's own provider keys
    val key: ((key: String) -> Unit)? = null,
    // where a plan or a provider key is connected
    val plans: (() -> Unit)? = null,
    // the connected services, with what an agent asks for chosen
    val service: ((AskedService) -> Unit)? = null,
    // the page that asks before it erases the session from the record, by its run
    val erase: ((RecordEraseRoute) -> Unit)? = null,
) {
    fun withDetails(details: () -> Unit) =
        BotRunRoutes(sessions, harnesses, models, agents, balance, programs, leftOpen, unsavedWork, amplifiers, fallback, details, key, plans, service, erase)
}

/** What the person does with the run itself. */
internal interface BotRunActions {
    fun retry() = Unit
    fun send() = Unit
    fun queue() = Unit
    fun stopTurn() = Unit
    // a session that was cut off goes on: [words] are sent as the person's message, and what the composer holds stays
    fun goOn(words: String) = Unit
    fun dismissNotice() = Unit
    // one job of the run, and a message that the agent hasn't read
    fun stopJob(jobId: String) = Unit
    fun takeBack(messageId: String) = Unit
    // an Sdk.SidecarBotCommand* value
    fun command(id: String) = Unit
    fun chooseLocalModel(name: String) = Unit
    fun loadOlder() = Unit
    fun loadNewer() = Unit
    fun goToNewest() = Unit
    fun setAtNewest(atNewest: Boolean) = Unit
}

/**
 * The words of what's left open, on T1's indicator (T35), and [short] where
 * they don't fit beside the other pills: amber once something waited on the
 * person for over a week. [onlyKept] is one that speaks of unsaved work alone,
 * and leads there.
 */
@Immutable
internal data class BotRunIndicator(val text: String, val amber: Boolean, val short: String = text, val onlyKept: Boolean = false)

/**
 * T1 drawn from state alone: the session and the pills, the run's transcript,
 * what waits on the person, and the composer. [waiting] has the cards over
 * the composer, which scroll among themselves and take at most half of the
 * window, so what is typed and what it answers stay in view. [work] is the
 * bar of the session's program (T26). [deadline] heads the run. In a low
 * window it stands over the composer, and while something waits on the person
 * the whole head stands there, under the card.
 */
@Composable
internal fun BotRunFrame(
    ui: BotRunUi?,
    host: SidecarHostState,
    // null for no session
    thread: BotThreadUi?,
    draft: TextFieldValue,
    onDraft: (TextFieldValue) -> Unit,
    routes: BotRunRoutes,
    actions: BotRunActions,
    links: BotThreadLinks,
    disclosures: BotDisclosureWords,
    indicator: BotRunIndicator? = null,
    work: (@Composable (low: Boolean) -> Unit)? = null,
    deadline: (@Composable (folded: Boolean) -> Unit)? = null,
    waiting: (@Composable () -> Unit)? = null,
) {
    BotConversation(
        head = { room ->
            if (room.low && waiting != null) return@BotConversation
            BotRunHead(ui, routes, actions, indicator, oneLine = room.oneLine)
            work?.invoke(room.low)
            if (deadline != null && !room.low) Box(Modifier.padding(vertical = KitSpace.s)) { deadline(room.folded) }
        },
        foot = { room ->
            if (waiting != null || deadline != null && room.low) {
                BoxWithConstraints(Modifier.weight(1f, fill = false).then(if (room.low) Modifier else Modifier.heightIn(max = room.height / 2))) {
                    // the edge of what stands under the card is seen
                    val card = if (room.low) maxHeight - KitSpace.l else maxHeight
                    CompositionLocalProvider(LocalKitCardRoom provides card) {
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
                            waiting?.invoke()
                            if (room.low && waiting != null) {
                                Column {
                                    BotRunHead(ui, routes, actions, indicator, oneLine = room.oneLine)
                                    work?.invoke(true)
                                }
                            }
                            if (room.low) deadline?.invoke(true)
                        }
                    }
                }
            }
            BotRunFoot(ui, takesMessage((ui?.read ?: pageReadOf(host)).shown.body), thread, draft, onDraft, actions)
        },
    ) { BotRunTranscript(ui, host, thread, actions, links, disclosures, routes) }
}

/**
 * The room that T1 has over the keyboard: [height] as it is, and [tall] and
 * [wide] by the text's size too, so that a high window is a low one at 200%.
 */
@Immutable
internal data class BotRoom(val height: Dp, val tall: Dp, val wide: Dp) {
    // no room for the deadline's actions under it
    val folded get() = tall < FOLDED_HEIGHT

    // the head, the deadline and the composer would leave nothing to read: a phone on its side, or with its keyboard open
    val low get() = tall < LOW_HEIGHT

    // on less, the session's name would be two letters beside the pills
    val oneLine get() = low && ONE_LINE_WIDTH <= wide
}

private val FOLDED_HEIGHT = 640.dp
private val LOW_HEIGHT = 480.dp
private val ONE_LINE_WIDTH = 360.dp

// what the composer and a card's two buttons need: they keep it where no two lines of the thread stay in view otherwise
private val FOOT_LEAST = 176.dp

/**
 * The shape of T1, which a session joined from another device takes too (T9):
 * what names it, its transcript, and under that what is typed. At least two
 * lines of the transcript stay in view over [foot].
 */
@Composable
internal fun BotConversation(
    head: @Composable ColumnScope.(room: BotRoom) -> Unit,
    foot: @Composable ColumnScope.(room: BotRoom) -> Unit,
    transcript: @Composable () -> Unit,
) {
    KitFrame(KitSurface.Page) {
        // no bar of the kit's stands here to keep clear of the status bar and a cut-out
        val bars = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
        BoxWithConstraints(Modifier.fillMaxSize().background(PageBackground).windowInsetsPadding(bars).aboveKeyboard()) {
            val scale = LocalDensity.current.fontScale
            val room = BotRoom(maxHeight, maxHeight / scale, maxWidth / scale)
            Layout(
                content = {
                    // over the transcript: a row that scrolls under it would take half of what it has to touch
                    Column(Modifier.zIndex(1f).fillMaxWidth().tabletReadableColumn().padding(horizontal = KitSpace.edge)) { head(room) }
                    Box(Modifier.fillMaxSize()) { transcript() }
                    Column(
                        Modifier.fillMaxWidth().tabletReadableColumn().padding(horizontal = KitSpace.edge).padding(bottom = KitSpace.m),
                        verticalArrangement = Arrangement.spacedBy(KitSpace.s),
                    ) { foot(room) }
                },
                modifier = Modifier.fillMaxSize(),
            ) { (top, middle, bottom), constraints ->
                val whole = constraints.copy(minHeight = 0)
                val named = top.measure(whole)
                val left = (constraints.maxHeight - named.height).coerceAtLeast(0)
                val lines = (KitType.body.lineHeight * 2).roundToPx()
                val typed = bottom.measure(whole.copy(maxHeight = (left - lines).coerceAtLeast(FOOT_LEAST.roundToPx()).coerceAtMost(left)))
                val read = middle.measure(whole.copy(maxHeight = left - typed.height))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    named.place(0, 0)
                    read.place(0, named.height)
                    typed.place(0, constraints.maxHeight - typed.height)
                }
            }
        }
    }
}

/** The session, which opens the others (T9), and under it the four pills and what's left open, or all of it on [oneLine]. */
@Composable
private fun BotRunHead(ui: BotRunUi?, routes: BotRunRoutes, actions: BotRunActions, indicator: BotRunIndicator?, oneLine: Boolean) {
    val session = ui?.session
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (oneLine) KitSpace.s else 0.dp)) {
        val open = routes.sessions
        val opens = if (open == null) Modifier else {
            Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.bot_sessions_title), onClick = open)
        }
        Row(
            (if (oneLine) Modifier.atMost(1f / 3) else Modifier.weight(1f)).clip(KitShape.small).then(opens).heightIn(min = KitSpace.target),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
        ) {
            Text(
                session?.name?.ifEmpty { null } ?: stringResource(R.string.bot_run_new_session),
                modifier = Modifier.weight(1f, fill = false).semantics { heading() },
                style = KitType.body, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (session != null && 0 < session.contextWindow) {
                Text(
                    stringResource(R.string.bot_run_context_percent, session.contextPercent),
                    style = KitType.detail, color = if (session.contextNearFull) Amber else TextMuted,
                )
            }
            if (open != null) Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = TextFaint)
        }
        if (oneLine) BotRunPills(ui, routes, indicator, Modifier.weight(1f), shared = true)
        val menu = buildList {
            if (session != null) {
                add(KitAction(stringResource(R.string.bot_run_new_session)) { actions.command(Sdk.SidecarBotCommandNew) })
                add(KitAction(stringResource(R.string.bot_run_compact)) { actions.command(Sdk.SidecarBotCommandCompact) })
            }
            routes.programs?.let { add(KitAction(stringResource(R.string.bot_programs_title), onClick = it)) }
            if (session == null) {
                routes.details?.let { add(KitAction(stringResource(R.string.amp_title), onClick = it)) }
            } else {
                routes.details?.let { add(KitAction(stringResource(R.string.burner_details), onClick = it)) }
                routes.amplifiers?.let { open -> add(KitAction(stringResource(R.string.amp_title)) { open(session.agentId) }) }
                routes.erase?.takeIf { session.runId.isNotEmpty() }?.let { open ->
                    add(KitAction(stringResource(R.string.record_erase_menu), danger = true) { open(RecordEraseRoute(session.runId)) })
                }
            }
        }
        if (menu.isNotEmpty()) KitMenuButton(menu, stringResource(R.string.burner_more))
    }
    if (!oneLine) BotRunPills(ui, routes, indicator)
}

// the pills fade into the page at an end where more of them are out of sight; of the mask's color only its opacity counts
private fun Modifier.fadesWhereItGoesOn(state: ScrollState): Modifier = this
    .graphicsLayer {
        compositingStrategy = if (state.canScrollForward || state.canScrollBackward) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }
    .drawWithContent {
        drawContent()
        val reach = KitSpace.xl.toPx().coerceAtMost(size.width / 2)
        val onward = layoutDirection == LayoutDirection.Ltr
        if (if (onward) state.canScrollBackward else state.canScrollForward) {
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, TextPrimary), 0f, reach), size = Size(reach, size.height), blendMode = BlendMode.DstIn)
        }
        if (if (onward) state.canScrollForward else state.canScrollBackward) {
            val from = size.width - reach
            drawRect(
                Brush.horizontalGradient(listOf(TextPrimary, Color.Transparent), from, size.width),
                topLeft = Offset(from, 0f), size = Size(reach, size.height), blendMode = BlendMode.DstIn,
            )
        }
    }

// no wider than a part of what holds it
private fun Modifier.atMost(part: Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = (constraints.maxWidth * part).toInt()))
    layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
}

/**
 * The harness, the model, the agents, the balance and what's left open. Each
 * keeps its words, and where they don't fit beside each other the row
 * scrolls; only a name wider than half of the row is cut (Q-UI-11). They
 * stand closer where the session's name has its line [shared] with them.
 */
@Composable
private fun BotRunPills(ui: BotRunUi?, routes: BotRunRoutes, indicator: BotRunIndicator?, modifier: Modifier = Modifier, shared: Boolean = false) {
    val numbers = LocalConfiguration.current.locales[0]
    val wide = LocalWindowLayout.current.isMediumWidthOrWider
    val side = if (wide && !shared) KitSpace.m else KitSpace.s
    val gap = if (wide && !shared) KitSpace.s else KitSpace.xs
    val model = ui?.model
    val seen = model?.let { modelSeenWords(seenLabel(it.seen)) }
    val agents = ui?.agentCount
    val before = listOf(
        BotRunPill(stringResource(R.string.bot_run_this_device), routes.harnesses),
        BotRunPill(model?.shortName ?: stringResource(R.string.models_title), routes.models, spoken = model?.let { kitFacts(it.name, seen) }, isName = true),
    ) + listOfNotNull(
        // the person's own plan, which its work counts toward
        model?.planName?.ifEmpty { null }?.let { BotRunPill(stringResource(R.string.plans_using, it), routes.plans) },
    )
    // a number alone says nothing: it has its word where there is room, and the Bot's own mark where there isn't
    val named = if (agents == null) {
        BotRunPill(stringResource(R.string.bot_feed_title), routes.agents)
    } else {
        BotRunPill(
            pluralStringResource(R.plurals.bot_harnesses_sessions, agents.toInt(), agents.toInt()), routes.agents, tone = if (ui.agentsWait) Amber else null,
            spoken = stringResource(if (ui.agentsWait) R.string.bot_run_agents_waiting else R.string.bot_run_agents_active, agents),
        )
    }
    val marked = if (agents == null) named else named.copy(text = numbers.count(agents), icon = R.drawable.main_nav_bot)
    val balance = ui?.balanceNanoUsd?.let { BotRunPill(kitMoney(it, KitMoney.Balance, numbers), routes.balance) }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val widest = maxWidth / 2
        fun size(pill: BotRunPill) = measurer.measure(pill.text, KitType.detail, softWrap = false, maxLines = 1).size
        fun width(pill: BotRunPill): Dp {
            val whole = with(density) { size(pill).width.toDp() } + side * 2 + if (pill.icon == null) 0.dp else KitSpace.l + KitSpace.xs
            return if (pill.isName) whole.coerceAtMost(widest) else whole
        }
        val open = indicator?.let { BotRunPill(it.text, if (it.onlyKept) routes.unsavedWork else routes.leftOpen, tone = if (it.amber) Amber else null) }
        // the same facts are spoken where one count stands for them
        val counted = indicator?.let { open?.copy(text = it.short, spoken = it.text) }
        fun row(agentsPill: BotRunPill, last: BotRunPill?) = before + listOfNotNull(agentsPill, balance, last)
        // the fullest words that stand whole on one line; the shortest scroll where even they don't
        val rows = if (wide) listOf(row(named, open), row(named, counted), row(marked, counted)) else listOf(row(marked, open), row(marked, counted))
        val pills = rows.firstOrNull { row -> row.fold(-gap) { sum, pill -> sum + width(pill) + gap } <= maxWidth } ?: rows.last()
        // some scripts have taller lines than others, a model's name beside an Arabic word
        val line = with(density) { pills.maxOf { size(it).height }.toDp() }
        val scroll = rememberScrollState()
        Row(Modifier.fadesWhereItGoesOn(scroll).horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
            pills.forEach { Pill(it, side, line, widest = if (it.isName) widest else Dp.Infinity) }
        }
    }
}

/** One of the head's pills. [spoken] is what a screen reader hears where [text] says less. A person's or a model's name may end in an ellipsis. */
private data class BotRunPill(
    val text: String,
    val onOpen: (() -> Unit)?,
    val tone: Color? = null,
    val spoken: String? = null,
    val isName: Boolean = false,
    @DrawableRes val icon: Int? = null,
)

/** A short fact with its page behind it, whole up to [widest], on a line [line] high. */
@Composable
private fun Pill(pill: BotRunPill, side: Dp, line: Dp, widest: Dp) {
    Box(
        Modifier
            .then(if (pill.onOpen == null) Modifier else Modifier.clickable(role = Role.Button, onClick = pill.onOpen))
            .heightIn(min = KitSpace.target),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .widthIn(max = widest)
                .border(KitSpace.hairline, MainBorderBase, KitShape.full)
                .padding(horizontal = side, vertical = KitSpace.xs)
                .heightIn(min = line),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KitSpace.xs),
        ) {
            if (pill.icon != null) Icon(painterResource(kitMark(pill.icon, KitSpace.l)), contentDescription = null, tint = pill.tone ?: TextPrimary, modifier = Modifier.size(KitSpace.l))
            Text(
                pill.text,
                if (pill.spoken == null) Modifier else Modifier.semantics { contentDescription = pill.spoken },
                style = KitType.detail, color = pill.tone ?: TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BotRunTranscript(
    ui: BotRunUi?,
    host: SidecarHostState,
    thread: BotThreadUi?,
    actions: BotRunActions,
    links: BotThreadLinks,
    disclosures: BotDisclosureWords,
    routes: BotRunRoutes,
) {
    val ready = ui != null && ui.read.shown.body == KitBody.Content
    val read = ui?.read ?: pageReadOf(host)
    val empty = stringResource(R.string.bot_run_ask)
    val hostWords = pageWords(read, host, empty = empty, failed = stringResource(R.string.bot_run_open_failed))
    val failed = stringResource(R.string.something_went_wrong)
    val threadWords = KitReadWords(empty = empty, failed = failed, unavailable = stringResource(R.string.bot_run_gone_away))
    val trimmed = stringResource(R.string.bot_run_trimmed)
    val incomplete = stringResource(R.string.bot_run_incomplete)
    val none = if (thread == null) ui?.noModel else null
    val waysToAModel = stringResource(R.string.model_none_ways)
    val notChecked = threadNotCheckedWords(thread?.notChecked.orEmpty())
    val state = rememberKitWindowState()
    val ways = rememberCallLinks(links, state, thread?.window?.rows.orEmpty())
    KitWindowList(
        window = thread?.window ?: KitWindow(emptyList(), KitNewest.Last),
        failed = failed,
        onOlder = actions::loadOlder,
        onNewer = actions::loadNewer,
        state = state,
        onFollowing = actions::setAtNewest,
        onCard = false,
        head = {
            when {
                // what the device can't do is said over a transcript that is still here to read
                !ready -> read(read.shown, hostWords, onRetry = actions::retry) {}
                // what they write under it stays in its field
                none != null -> noModel(none, waysToAModel, none.ways.filter { routes.way(it) != null }) {
                    NoModelWayRow(it, onOpen = routes.way(it))
                }
                thread == null -> note(empty)
                else -> read(thread.read.shown, threadWords, onRetry = actions::goToNewest) {}
            }
            when {
                thread == null -> {}
                thread.olderUnavailable -> note(trimmed)
                thread.incomplete -> note(incomplete)
            }
            notChecked.forEach { note(it) }
        },
    ) { row -> BotThreadRowContent(row, thread?.texts?.get(row.key)?.string.orEmpty(), ways, disclosures) }
    if (thread != null) BotToNewest(state, actions::goToNewest)
}

/** The page that gives a person without a model one, null where there is none. */
private fun BotRunRoutes.way(way: NoModelWayUi): (() -> Unit)? = when (way.wayId) {
    // the list of models downloads it
    Sdk.SidecarNoModelWayDownload -> models
    Sdk.SidecarNoModelWayPlans -> plans
    Sdk.SidecarNoModelWayComputer -> harnesses
    else -> null
}

/** The way back to the newest row of a transcript, while the person reads above it. */
@Composable
internal fun BotToNewest(state: KitWindowState, onNewest: () -> Unit) {
    if (state.following) return
    BoxWithConstraints(Modifier.fillMaxSize().padding(KitSpace.m), contentAlignment = Alignment.BottomCenter) {
        // where the window leaves less than its height, it would stand over the head
        if (maxHeight < KitSpace.target) return@BoxWithConstraints
        IconButton(
            onClick = {
                onNewest()
                state.follow()
            },
            modifier = Modifier.clip(KitShape.full).background(PageBackground).border(KitSpace.hairline, MainBorderBase, KitShape.full),
        ) { Icon(Icons.Filled.ArrowDownward, contentDescription = stringResource(R.string.bot_run_newest), tint = TextPrimary) }
    }
}

/** What went wrong, what waits to be taken, the commands that what is typed can become, and the composer. */
@Composable
private fun BotRunFoot(
    ui: BotRunUi?, takesMessage: Boolean, thread: BotThreadUi?, draft: TextFieldValue, onDraft: (TextFieldValue) -> Unit, actions: BotRunActions,
) {
    if (thread?.follow == Sdk.SidecarThreadReconnecting) KitStaleLine(stringResource(R.string.sidecar_state_offline))
    ui?.notice?.let { notice ->
        val failed = notice.id in FAILED_NOTICES
        Text(
            noticeWords(notice),
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.dismiss), onClick = actions::dismissNotice)
                .padding(vertical = KitSpace.s)
                .semantics { liveRegion = LiveRegionMode.Polite },
            style = KitType.detail, color = if (failed) Red else TextMuted,
        )
    }
    if (ui?.session?.cutOff == true) {
        val words = stringResource(R.string.bot_session_go_on)
        KitMessage(stringResource(R.string.bot_session_cut_off), action = if (ui.canGoOn) KitAction(words) { actions.goOn(words) } else null, inCard = true)
    }
    ui?.model?.let { BotRunHold(it, actions) }
    if (thread != null) BotQueuedMessages(thread.queued, thread.waitingToGo, ui?.acts ?: BotRunActs(), actions::takeBack)
    ui?.acts?.let { BotActFailed(it) }
    ui?.commands?.forEach { command ->
        KitRow(title = "/$command", supporting = commandWords(command), onClick = { actions.command(command) })
    }
    val name = ui?.session?.name.orEmpty()
    val placeholder = if (name.isEmpty()) stringResource(R.string.bot_run_placeholder) else stringResource(R.string.bot_run_reply_to, name)
    if (0 < (ui?.draftOverByteCount ?: 0)) KitNote(stringResource(R.string.bot_run_too_long))
    if (!takesMessage && draft.text.isEmpty()) return
    if (ui?.canStop == true && ui.model?.stopCharged == true) KitNote(stringResource(R.string.bot_run_stop_charged))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            BotComposer(
                value = draft, onChange = onDraft, placeholder = placeholder, canSend = ui?.canSend == true, sending = ui?.sending == true, onSend = actions::send,
                enabled = takesMessage,
                sendLabel = stringResource(if (ui?.canQueue == true) R.string.bot_run_steer else R.string.send),
            )
        }
        // a message steers the work under way; the menu has it wait for all of it, and stops the turn
        val more = buildList {
            if (ui?.canQueue == true) add(KitAction(stringResource(R.string.bot_run_queue), enabled = ui.canSend, onClick = actions::queue))
            if (ui?.canStop == true) add(KitAction(stringResource(R.string.bot_run_stop), danger = true, onClick = actions::stopTurn))
        }
        if (more.isNotEmpty()) KitMenuButton(more, stringResource(R.string.bot_run_stop))
    }
}

/** Why the chosen model can't be sent to, with this device's own beside it where there is one. */
@Composable
private fun BotRunHold(model: BotRunModel, actions: BotRunActions) {
    val words = when (model.holdReason) {
        Sdk.SidecarBotHoldReview -> R.string.attached_title
        Sdk.SidecarBotHoldTeam -> R.string.models_team_tee_floor
        Sdk.SidecarBotHoldTeamTierOff -> R.string.model_tiers_model_off_team
        Sdk.SidecarBotHoldTierOff -> R.string.model_tiers_model_off
        Sdk.SidecarBotHoldRefused -> R.string.models_not_allowed
        else -> return
    }
    KitNote(stringResource(words))
    if (model.localModel.isNotEmpty()) {
        KitRow(title = stringResource(R.string.bot_run_this_device), supporting = model.localModel, onClick = { actions.chooseLocalModel(model.localModel) })
    }
}

@Composable
private fun commandWords(command: String): String? = when (command) {
    Sdk.SidecarBotCommandNew -> stringResource(R.string.bot_run_new_session)
    Sdk.SidecarBotCommandCompact -> stringResource(R.string.bot_run_compact_title)
    Sdk.SidecarBotCommandModel -> stringResource(R.string.bot_run_models_title)
    Sdk.SidecarBotCommandTemplates -> stringResource(R.string.templates)
    else -> null
}

// what failed has no full stop, so the reason is a line of its own
internal fun withReason(failed: String, reason: String?): String = listOf(failed, reason).filterNot { it.isNullOrBlank() }.joinToString("\n")

/** Why the Bot didn't take a message, a model or a compacting, an Sdk.SidecarBotFailed* value. Null for a cause this build doesn't know. */
@Composable
internal fun botFailedWords(id: String): String? = when (id) {
    // the agents' settings are in the person's own storage
    Sdk.SidecarBotFailedNotReady, Sdk.SidecarBotFailedNoVault -> stringResource(R.string.storage_being_set_up)
    Sdk.SidecarBotFailedNothingToCompact -> stringResource(R.string.bot_run_compact_nothing)
    Sdk.SidecarBotFailedPickModel -> stringResource(R.string.bot_run_pick_model)
    else -> null
}

@Composable
private fun noticeWords(notice: BotRunNotice): String = when (notice.id) {
    Sdk.SidecarBotNoticeUnknownCommand -> stringResource(R.string.bot_run_unknown_command, notice.text)
    Sdk.SidecarBotNoticeUnknownModel -> stringResource(R.string.bot_run_unknown_model, notice.text)
    Sdk.SidecarBotNoticeNextModel -> stringResource(R.string.bot_run_next_model, notice.text)
    Sdk.SidecarBotNoticeNoSession -> stringResource(R.string.bot_run_no_session)
    Sdk.SidecarBotNoticeSendOffline -> kitFacts(stringResource(R.string.bot_run_send_failed), stringResource(R.string.bot_agent_status_offline)).orEmpty()
    Sdk.SidecarBotNoticeSendUnsure -> stringResource(R.string.bot_agents_send_unsure)
    Sdk.SidecarBotNoticeStopFailed -> stringResource(R.string.something_went_wrong)
    // the core's own error is English and no sentence for a person, so it isn't shown
    else -> withReason(stringResource(R.string.bot_run_send_failed), botFailedWords(notice.failedId))
}

private val FAILED_NOTICES = setOf(
    Sdk.SidecarBotNoticeSendFailed, Sdk.SidecarBotNoticeSendOffline, Sdk.SidecarBotNoticeSendUnsure, Sdk.SidecarBotNoticeStopFailed,
)
