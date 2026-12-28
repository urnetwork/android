package com.bringyour.network.ui.kit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.MainBorderBase

/**
 * The rows of a long list that its controller holds now, in the order they
 * draw, and where the list stands past them at either end. The controller
 * loads and drops the rows; the list keeps the person's place.
 */
@Immutable
internal data class KitWindow<R : KitRowValue>(
    val rows: List<R>,
    val newest: KitNewest,
    val older: KitMore = KitMore.End,
    val newer: KitMore = KitMore.End,
    // the snapshot's: it also rises while a row's own text grows
    val version: Long = 0,
) {
    val before: KitMore get() = if (newest == KitNewest.Last) older else newer
    val after: KitMore get() = if (newest == KitNewest.Last) newer else older
}

/** Where a [KitWindowList] stands, kept through a rotation. */
@Stable
internal class KitWindowState(val list: LazyListState, following: Boolean = true) {
    /** The person is at the newest row, which stays in view as rows arrive. */
    var following by mutableStateOf(following)
        internal set

    /** Goes to the newest row of the window and follows it again. */
    fun follow() {
        following = true
    }

    /** Brings the row of this [key] to the top and no longer follows the newest. A row the window doesn't hold moves nothing. */
    fun show(key: String) {
        val place = keys.indexOf(key)
        if (place < 0) return
        following = false
        left = list.layoutInfo
        list.requestScrollToItem(list.layoutInfo.totalItemsCount - keys.size + place)
    }

    // the entries as they are drawn, after the head's
    internal var keys: List<String> = emptyList()

    // what the list had measured when a row was last asked for. Until it is measured again, whether it can scroll on is
    // still said of the place it left, and at the newest row that would follow it again at once
    internal var left: LazyListLayoutInfo? = null
}

@Composable
internal fun rememberKitWindowState(list: LazyListState = rememberLazyListState()): KitWindowState {
    return rememberSaveable(list, saver = Saver({ it.following }, { KitWindowState(list, it) })) { KitWindowState(list) }
}

/**
 * A list its controller holds a window of: a session's thread, a mailbox, a
 * log. It asks for the next rows a little before the person reaches an end,
 * keeps the row being read where it is as rows come and go at either end,
 * and follows the newest row only while the person is at it.
 *
 * [failed] stands with its Retry at an end whose rows couldn't be read; the
 * rows already here stay. [onCard] draws the rows on cards with hairlines, a
 * card to a group; a thread draws its own.
 */
@Composable
internal fun <R : KitRowValue> KitWindowList(
    window: KitWindow<R>,
    failed: String,
    onOlder: () -> Unit,
    onNewer: () -> Unit,
    modifier: Modifier = Modifier,
    state: KitWindowState = rememberKitWindowState(),
    // the person came to the newest row or left it: a controller drops no row that is being read
    onFollowing: (Boolean) -> Unit = {},
    onCard: Boolean = true,
    // the name over a group of rows (KitRowValue.group)
    groupTitle: (String) -> String = { it },
    // over the rows and scrolling with them: a search field, filters, what the read shows
    head: KitColumnScope.() -> Unit = {},
    // under the last row of a list that starts at its newest: a setting of what is listed
    tail: KitColumnScope.() -> Unit = {},
    row: @Composable (R) -> Unit,
) {
    val entries = remember(window.rows, window.before, window.after) { kitEntries(window) }
    val onBefore = if (window.newest == KitNewest.Last) onOlder else onNewer
    val onAfter = if (window.newest == KitNewest.Last) onNewer else onOlder
    KeepPlace(window, entries, state)
    AskNearEnds(window, state, onBefore, onAfter)
    val tellFollowing by rememberUpdatedState(onFollowing)
    LaunchedEffect(state.following) { tellFollowing(state.following) }
    LazyColumn(
        modifier.tabletReadableColumn().fillMaxSize(),
        state.list,
        contentPadding = kitColumnPadding,
        verticalArrangement = if (window.newest == KitNewest.Last) ThreadAtEnd(entries.size) else Arrangement.Top,
    ) {
        val column = KitColumnScope(this)
        column.head()
        val gap = column.gapBefore(KitBlock.Card)
        items(entries, key = { it.key }, contentType = { it.kind }) { entry ->
            val top = Modifier.padding(top = if (entry === entries.first()) gap else KitSpace.gap(entry.gap))
            when (entry.kind) {
                KitEntryKind.Before -> KitMoreLine(window.before, failed, onBefore, top)
                KitEntryKind.After -> KitMoreLine(window.after, failed, onAfter, top)
                KitEntryKind.Group -> KitSectionTitle(groupTitle(entry.group), top)
                // it has no height: a list put at it shows its end, whatever the last row's height
                KitEntryKind.Mark -> Spacer(Modifier.fillMaxWidth())
                KitEntryKind.Row -> Column(if (onCard) top.kitSegment(entry.place, kitCardColor(), MainBorderBase) else top) {
                    entry.row?.let { row(it) }
                }
            }
        }
        column.tail()
    }
}

// A thread shorter than its page: its [count] entries stand at the end, by the field that answers it, and the head stays at the top.
private data class ThreadAtEnd(val count: Int) : Arrangement.Vertical {
    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        kitThreadPlaces(totalSize, sizes, count).copyInto(outPositions)
    }
}

// The effect runs before the new rows are measured, in the frame that brings
// them, so neither the row being read nor the newest is ever drawn out of place.
@Composable
private fun <R : KitRowValue> KeepPlace(window: KitWindow<R>, entries: List<KitEntry<R>>, state: KitWindowState) {
    val newest = window.newest
    val drawn = remember(state) { Drawn<R>() }
    SideEffect {
        if (drawn.entries !== entries) state.keys = entries.map { it.key }
        val old = drawn.entries
        if (old === entries && drawn.version == window.version) return@SideEffect
        drawn.entries = entries
        drawn.version = window.version
        if (state.following) {
            state.toNewest(newest)
        } else if (old != null && old !== entries) {
            val seen = state.list.layoutInfo.visibleItemsInfo.map { KitSeen(it.key, it.index, it.offset) }
            kitAnchor(seen, old, entries)?.let { state.list.requestScrollToItem(it.index, -it.offset) }
        }
    }
    val holdsNewest by rememberUpdatedState(window.newer == KitMore.End)
    LaunchedEffect(state, newest) {
        val list = state.list
        var last: Pair<Int, Int>? = null
        snapshotFlow {
            val away = if (newest == KitNewest.Last) list.canScrollForward else list.canScrollBackward
            val measured = list.layoutInfo !== state.left
            Triple(list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset, away || !holdsNewest, measured)
        }.collect { (place, away, measured) ->
            if (!measured) return@collect
            state.following = kitFollows(state.following, away, moved = last != null && place != last)
            // the keyboard, a fold or a row that grew moved the end, and the person didn't
            last = if (away && state.following) state.toNewest(newest) else place
        }
    }
}

// what the list was last given, not state: nothing draws it
private class Drawn<R : KitRowValue> {
    var entries: List<KitEntry<R>>? = null
    var version = 0L
}

// the place it asks for, as the list states it until it is measured
private fun KitWindowState.toNewest(newest: KitNewest): Pair<Int, Int> {
    val index = if (newest == KitNewest.Last) PAST_END else 0
    list.requestScrollToItem(index)
    return index to 0
}

// a list put past its items stands at its last one, which is the mark
private const val PAST_END = Int.MAX_VALUE / 2

@Composable
private fun <R : KitRowValue> AskNearEnds(
    window: KitWindow<R>,
    state: KitWindowState,
    onBefore: () -> Unit,
    onAfter: () -> Unit,
) {
    val rows = window.rows
    val first = rows.firstOrNull()?.key ?: return
    val last = rows.last().key
    // the rows from which the next ones are asked for
    val near = KitRuleSettings.default().nearRowCount
    val nearBefore by nearEnd(state, rows, KitEntry.BEFORE) { it.take(near) }
    val nearAfter by nearEnd(state, rows, KitEntry.AFTER) { it.takeLast(near) }
    val askBefore by rememberUpdatedState(onBefore)
    val askAfter by rememberUpdatedState(onAfter)
    // the end row is in the key: a page that lands with the person still near it asks for the next
    LaunchedEffect(nearBefore, window.before, first) { if (nearBefore && window.before == KitMore.Ready) askBefore() }
    LaunchedEffect(nearAfter, window.after, last) { if (nearAfter && window.after == KitMore.Ready) askAfter() }
}

@Composable
private fun <R : KitRowValue> nearEnd(state: KitWindowState, rows: List<R>, line: String, end: (List<R>) -> List<R>) =
    remember(state, rows) {
        val keys = end(rows).map { it.key }.toSet() + line
        derivedStateOf { state.list.layoutInfo.visibleItemsInfo.any { it.key in keys } }
    }
