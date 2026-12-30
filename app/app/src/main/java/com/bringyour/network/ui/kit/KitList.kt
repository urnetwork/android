package com.bringyour.network.ui.kit

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import com.bringyour.network.R
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.components.expandableRow
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.StatusGreen
import com.bringyour.network.ui.theme.StatusRed
import com.bringyour.network.ui.theme.StatusYellow
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import java.text.NumberFormat

/**
 * A page's one scrolling column, lazy, in the readable width, from one left
 * edge. Its blocks are the functions of [KitColumnScope], which also give the
 * space between two blocks (kitGap), so no page writes a spacer.
 */
@Composable
internal fun KitColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    content: KitColumnScope.() -> Unit,
) {
    LazyColumn(
        modifier = modifier.tabletReadableColumn().fillMaxSize(),
        state = state,
        contentPadding = kitColumnPadding,
    ) {
        KitColumnScope(this).content()
    }
}

internal val kitColumnPadding = PaddingValues(start = KitSpace.edge, end = KitSpace.edge, top = KitSpace.s, bottom = KitSpace.xl)

/** The blocks of a [KitColumn], in their order. Every key is unique in its column and stays with its content. */
@Stable
internal class KitColumnScope(private val list: LazyListScope) {
    private var previous: KitBlock? = null

    fun gapBefore(next: KitBlock): Dp = KitSpace.gap(kitGap(previous, next)).also { previous = next }

    /** The name of the cards under it, and at most one action on them all. */
    fun title(text: String, key: Any = "title:$text", action: KitAction? = null) {
        val gap = gapBefore(KitBlock.Title)
        list.item(key, contentType = KitBlock.Title) { KitSectionTitle(text, Modifier.padding(top = gap), action) }
    }

    /** A line that folds the cards under it away. The page says which are drawn. */
    fun fold(text: String, open: Boolean, key: Any, onToggle: () -> Unit) {
        val gap = gapBefore(KitBlock.Title)
        list.item(key, contentType = KitBlock.Title) { KitFoldHead(text, open, onToggle, Modifier.padding(top = gap)) }
    }

    /** The few rows a page always has, on one card. */
    fun group(key: Any, content: @Composable () -> Unit) {
        val gap = gapBefore(KitBlock.Card)
        list.item(key) { KitGroup(Modifier.padding(top = gap), content) }
    }

    /** The person's things on one card, composed only as they scroll into view. One that needs more than a row has them under one another. */
    fun <T> rows(items: List<T>, key: (T) -> Any, row: @Composable (T) -> Unit) {
        if (items.isEmpty()) return
        val gap = gapBefore(KitBlock.Card)
        list.itemsIndexed(items, key = { _, item -> key(item) }, contentType = { _, _ -> ROW }) { index, item ->
            Column(
                Modifier
                    .padding(top = if (index == 0) gap else KitSpace.none)
                    .kitSegment(kitPlace(index, items.size), kitCardColor(), MainBorderBase),
            ) {
                CompositionLocalProvider(LocalKitInCard provides true) { row(item) }
            }
        }
    }

    /** Quiet words that keep to the card above them. */
    fun note(text: String, key: Any = "note:$text", tone: KitTone = KitTone.Neutral) {
        val gap = gapBefore(KitBlock.Note)
        list.item(key, contentType = KitBlock.Note) { KitNote(text, Modifier.padding(top = gap), tone) }
    }

    /** Anything else: a search field, a choice, an attention card, a chart. One that is a [KitBlock.Note] keeps to what is above it. */
    fun block(key: Any, kind: KitBlock = KitBlock.Other, content: @Composable () -> Unit) {
        val gap = gapBefore(kind)
        list.item(key) { Column(Modifier.padding(top = gap).fillMaxWidth()) { content() } }
    }

    /**
     * What a read shows: its [content], or what stands in its
     * place, and over content kept from an earlier read the dated line.
     * [skeletonRows] is how many rows the content most likely has.
     */
    fun read(
        shown: KitShown,
        words: KitReadWords,
        onRetry: () -> Unit,
        key: String = "read",
        skeletonRows: Int = 3,
        skeletonLines: Int = 2,
        // one part of a page rather than the page's whole content
        inCard: Boolean = false,
        content: KitColumnScope.() -> Unit,
    ) {
        if (shown.stale != KitStale.None && shown.body != KitBody.Failed && words.stale != null) {
            block("$key:stale") { KitStaleLine(words.stale, onRetry = onRetry.takeIf { shown.retry }) }
            if (shown.body == KitBody.Empty) {
                // nothing was there then. Whether something is now isn't known, so the page doesn't say that there is nothing
                words.emptyAction?.let { action -> block("$key:message") { KitButton(action, KitWeight.Text) } }
                return
            }
        }
        when (shown.body) {
            KitBody.Content -> content()
            KitBody.Skeleton -> {
                val gap = gapBefore(KitBlock.Card)
                list.item("$key:skeleton") { KitSkeleton(skeletonRows, Modifier.padding(top = gap), skeletonLines) }
            }
            else -> {
                val gap = gapBefore(KitBlock.Card)
                list.item("$key:message") {
                    // where the device keeps a storage from before it left its network, the way to it stands under why
                    val openStorage = LocalSignedOutStorage.current.takeIf { shown.body == KitBody.Unavailable }
                    KitMessage(
                        text = words.of(shown.body).orEmpty(),
                        modifier = Modifier.padding(top = gap),
                        action = when {
                            shown.retry -> KitAction(stringResource(R.string.retry), onClick = onRetry)
                            shown.body == KitBody.Empty -> words.emptyAction
                            shown.body == KitBody.Locked -> words.unlock
                            shown.body == KitBody.Unavailable -> words.unavailableAction
                            else -> null
                        },
                        inCard = inCard,
                    )
                    if (openStorage != null) {
                        KitGroup(Modifier.padding(top = KitSpace.m)) {
                            KitRow(stringResource(R.string.account_storage), end = KitEnd.Go(), onClick = openStorage)
                        }
                    }
                }
            }
        }
    }

    /**
     * A list in groups that takes its form from how much it holds (kitTier,
     * kitOpenGroups): a small one shows every row; past twelve, a compact
     * window opens what is urgent and folds the rest under their counts, and
     * a wide one opens all. The groups and their rows keep their order in
     * every form. A large list also gets [counts] and filters over it and
     * [more] under it.
     */
    fun <T> sections(
        sections: List<KitSection<T>>,
        folds: KitFolds,
        key: (T) -> Any,
        // the row whose detail is open: its group stays open
        selected: (T) -> Boolean = { false },
        // a short list drops the names of its groups, where they only say when
        plainWhenSmall: Boolean = false,
        row: @Composable (T) -> Unit,
    ) {
        val held = sections.filter { it.items.isNotEmpty() }
        if (plainWhenSmall && folds.tier == KitTier.Small) {
            rows(held.flatMap { it.items }, key, row)
            return
        }
        val foldable = folds.foldable
        val open = folds.open(held.map { KitGroupInfo(it.key, it.items.size, it.urgent, it.items.any(selected)) })
        held.forEach { section ->
            val isOpen = section.key in open
            val gap = if (foldable) KitSpace.gap(if (previous == null) KitGap.None else KitGap.Tight) else gapBefore(KitBlock.Title)
            previous = KitBlock.Title
            list.item("section:${section.key}", contentType = SECTION) {
                KitSectionHead(
                    title = section.title,
                    count = section.items.size,
                    open = isOpen,
                    onToggle = if (foldable) ({ folds.choose(section.key, !isOpen) }) else null,
                    modifier = Modifier.padding(top = gap),
                )
            }
            if (isOpen) rows(section.items, key, row)
        }
    }

    /** The states of a large list: a strip of the whole, and each with its count, which filters the list by it. */
    fun <T> counts(counts: List<KitCount<T>>, selected: Set<T>, key: String = "counts", onToggle: (T) -> Unit) {
        block(key) { KitCounts(counts, selected, onToggle) }
    }

    /** The end of a list that comes in pages: it asks for the next one as it scrolls into view. A list with a window is a [KitWindowList]. */
    fun more(state: KitMore, failed: String, key: String = "more", onMore: () -> Unit) {
        if (state == KitMore.End) return
        val gap = gapBefore(KitBlock.Card)
        list.item(key) {
            if (state == KitMore.Ready) LaunchedEffect(Unit) { onMore() }
            KitMoreLine(state, failed, onMore, Modifier.padding(top = gap))
        }
    }

    private companion object {
        const val ROW = "row"
        const val SECTION = "section"
    }
}

/** One state of a large list, with how many are in it. */
@Immutable
internal data class KitCount<T>(val key: T, val label: String, val count: Int, val tone: KitTone = KitTone.Neutral)

/** One group of a list. [key] stays with it while its rows change. */
@Immutable
internal data class KitSection<T>(
    val key: String,
    // four words or fewer; its count is drawn after it
    val title: String,
    val items: List<T>,
    // something in it waits on the person or failed
    val urgent: Boolean = false,
)

/** What stands for the rows past the end of those held: a row's outline, or why they didn't come. */
@Composable
internal fun KitMoreLine(state: KitMore, failed: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    if (state == KitMore.Failed) {
        KitMessage(failed, modifier, KitAction(stringResource(R.string.retry), onClick = onRetry), inCard = true)
    } else {
        KitSkeleton(1, modifier)
    }
}

/**
 * Which groups of a list the person opened or closed, kept through a rotation
 * and a change of width, with the list's size and its pane's width, which
 * decide the rest.
 */
@Stable
internal class KitFolds(
    val tier: KitTier,
    val wide: Boolean,
    private val chosen: MutableMap<String, Boolean>,
) {
    val foldable: Boolean get() = kitGroupsFold(tier, wide)

    fun open(groups: List<KitGroupInfo>): Set<String> = kitOpenGroups(groups, tier, wide, chosen)

    fun choose(key: String, open: Boolean) {
        chosen[key] = open
    }
}

/**
 * The folding of a list of [total] things: every one the person may see,
 * before a search or a filter. [wide] is by the list's own pane; by default
 * the whole window's, for a list with the window to itself.
 */
@Composable
internal fun rememberKitFolds(
    total: Int,
    wide: Boolean = LocalWindowLayout.current.isMediumWidthOrWider,
): KitFolds {
    val chosen = rememberSaveable(saver = foldSaver) { mutableStateMapOf<String, Boolean>() }
    val tier = kitTier(total)
    return remember(tier, wide, chosen) { KitFolds(tier, wide, chosen) }
}

private val foldSaver = listSaver<MutableMap<String, Boolean>, Any>(
    save = { map -> map.flatMap { (key, open) -> listOf(key, open) } },
    restore = { saved ->
        mutableStateMapOf<String, Boolean>().apply {
            saved.chunked(2).forEach { (key, open) -> put(key as String, open as Boolean) }
        }
    },
)

@Composable
private fun KitSectionHead(title: String, count: Int, open: Boolean, onToggle: (() -> Unit)?, modifier: Modifier) {
    val text = stringResource(R.string.bot_sessions_group_count, title, count)
    if (onToggle == null) {
        KitSectionTitle(text, modifier)
        return
    }
    KitFoldHead(text, open, onToggle, modifier)
}

@Composable
private fun KitFoldHead(text: String, open: Boolean, onToggle: () -> Unit, modifier: Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .focusRing(KitShape.group)
            .clip(KitShape.group)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onToggle)
            .expandableRow(expanded = open, onToggle = onToggle)
            .semantics { heading() }
            .heightIn(min = KitSpace.target),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = KitType.detail, color = TextMuted, modifier = Modifier.weight(1f))
        Icon(
            if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = TextFaint,
        )
    }
}

@Composable
private fun <T> KitCounts(counts: List<KitCount<T>>, selected: Set<T>, onToggle: (T) -> Unit) {
    val held = counts.filter { 0 < it.count }
    val shares = remember(held) { kitStripShares(held.map { it.count }) }
    val format = remember { NumberFormat.getIntegerInstance() }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
        // the chips under it say the same in words and by touch
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(KitSpace.track)
                .clip(KitShape.full)
                .clearAndSetSemantics {}
                .drawBehind {
                    var start = 0f
                    held.forEachIndexed { index, part ->
                        val width = size.width * shares[index]
                        val left = if (layoutDirection == LayoutDirection.Rtl) size.width - start - width else start
                        drawRect(part.tone.mark, Offset(left, 0f), Size(width, size.height))
                        start += width
                    }
                },
        )
        KitFilters(held.map { KitOption(it.key, it.label + " " + format.format(it.count)) }, selected, onToggle)
    }
}

/** A tone as a mark beside its words: 3:1 on a card, brighter than its text. */
private val KitTone.mark: Color
    get() = when (this) {
        KitTone.Neutral -> TextFaint
        KitTone.Info -> BlueMedium
        KitTone.Good -> StatusGreen
        KitTone.Caution -> StatusYellow
        KitTone.Danger -> StatusRed
    }
