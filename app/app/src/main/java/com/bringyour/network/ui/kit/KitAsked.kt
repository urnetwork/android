package com.bringyour.network.ui.kit

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.isSpecified
import com.bringyour.network.R
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.PageBackground
import java.security.MessageDigest
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * What a person decides on, where it may be longer than its place (decisions
 * 1155 and 1156). [read] says that its end was on screen, which everything
 * waits for that decides for the person: Approve, Yes, Allow, Send anyway,
 * Use the recommended answer, and a notice's I understand. It stays so for
 * this request, through a rotation too, and one that says something else
 * starts again from its top. Refusing never waits, nor does Not now.
 * [goesOn] while more is out of sight below.
 */
@Stable
internal class KitAsked<S : Any>(val scroll: S, val goesOn: Boolean, val read: Boolean, internal val place: KitAskedPlace, val toEnd: () -> Unit)

/** [request] as words that scroll: in a card ([KitAskedCard]) or in a sheet, which takes this as its `asked` ([KitSheet]). */
@Composable
internal fun rememberKitAsked(request: String): KitAsked<ScrollState> {
    val more = with(LocalDensity.current) { KitType.detail.lineHeight.roundToPx() }
    return rememberKitAsked(
        request = request,
        after = 0,
        scroll = { rememberScrollState() },
        scrolled = { value },
        // nothing is known before it was laid out
        goesOn = { maxValue != Int.MAX_VALUE && canScrollForward },
        ended = { end -> maxValue != Int.MAX_VALUE && kitWordsEnded(end, value, viewportSize, maxValue, more) },
        toEnd = { animateScrollTo(maxValue) },
    )
}

/** [request] as a page ([KitAskedPage]), whose last [after] blocks are no part of it. */
@Composable
internal fun rememberKitAskedPage(request: String, after: Int = 0): KitAsked<LazyListState> =
    rememberKitAskedPage(request, after, rowCount = { after }) { endInView(after) }

/**
 * [request] as the head of a list ([KitAskedList]), whose rows of these
 * [keys] are no part of it: once one of them is in view, the head's end is, or
 * was scrolled by. They are known by their keys, since the rows change before
 * the list is measured with them, and a count of them would be wrong until then.
 */
@Composable
internal fun rememberKitAskedHead(request: String, keys: Set<String>): KitAsked<LazyListState> {
    val rows by rememberUpdatedState(keys)
    return rememberKitAskedPage(request, after = 0, rowCount = { rows.size }) {
        layoutInfo.visibleItemsInfo.takeIf { it.isNotEmpty() }?.any { it.key in rows }
    }
}

@Composable
private fun rememberKitAskedPage(request: String, after: Int, rowCount: () -> Int, inView: LazyListState.() -> Boolean?): KitAsked<LazyListState> = rememberKitAsked(
    request = request,
    after = after,
    scroll = { rememberLazyListState() },
    scrolled = { firstVisibleItemIndex + firstVisibleItemScrollOffset },
    goesOn = { inView() == false },
    ended = { inView() == true },
    toEnd = {
        val end = (layoutInfo.totalItemsCount - 1 - rowCount()).coerceAtLeast(0)
        animateScrollToItem(end)
        // a last block higher than its place has only its beginning in view then
        val block = layoutInfo.visibleItemsInfo.firstOrNull { it.index == end }
        // above the list's bottom padding: flush with the view's edge, what marks the end of the head isn't laid out
        val rest = if (block == null) 0 else block.offset + block.size - (layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding)
        if (0 < rest) animateScrollBy(rest.toFloat())
    },
)

private fun LazyListState.endInView(after: Int): Boolean? = layoutInfo.run {
    visibleItemsInfo.lastOrNull()?.let { kitEndInView(it.index, it.offset + it.size, viewportEndOffset, totalItemsCount, after) }
}

@Composable
private fun <S : Any> rememberKitAsked(
    request: String,
    after: Int,
    scroll: @Composable () -> S,
    scrolled: S.() -> Int,
    goesOn: S.() -> Boolean,
    ended: S.(end: Int?) -> Boolean,
    toEnd: suspend S.() -> Unit,
): KitAsked<S> {
    val name = remember(request) { kitRequestName(request) }
    // the request whose end was seen, by what it says: no other one is ever taken for it
    var seen by rememberSaveable { mutableStateOf("") }
    // each has its own scroll, so that the end of the one before is not taken for its end
    val state = key(name) { scroll() }
    val place = remember(state) { KitAskedPlace { state.scrolled() } }
    val more by remember(state, after) { derivedStateOf { state.goesOn() } }
    val inView by remember(state, after) { derivedStateOf { state.ended(place.end) } }
    LaunchedEffect(name, inView) { if (inView) seen = name }
    val scope = rememberCoroutineScope()
    return KitAsked(state, goesOn = more, read = inView || seen == name, place = place) { scope.launch { state.toEnd() } }
}

/** A short name for all of [request], to keep in the place of a text that may be long. */
private fun kitRequestName(request: String): String =
    MessageDigest.getInstance("SHA-256").digest(request.toByteArray()).joinToString("") { "%02x".format(it) }

/** Where a request stands: what its texts and its end are measured by. */
@Stable
internal class KitAskedPlace(private val scrolled: () -> Int) {
    // "More below", while something is cut
    internal var more by mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy())

    // all of what scrolls
    internal var words: LayoutCoordinates? = null

    /** Where [kitAskedEnd] stands in the words; null where the request ends with them. */
    var end by mutableStateOf<Int?>(null)
        private set

    fun endsWith(line: LayoutCoordinates) {
        val words = words?.takeIf { it.isAttached } ?: return
        end = words.localPositionOf(line, Offset(0f, line.size.height.toFloat())).y.roundToInt()
    }

    /** How far down [text] is clear of "More below"; null for all of it. It is read as the text draws, so it follows the scroll. */
    fun clear(text: LayoutCoordinates?): Float? {
        scrolled()
        val more = more?.takeIf { it.isAttached } ?: return null
        return text?.takeIf { it.isAttached }?.localPositionOf(more, Offset.Zero)?.y
    }
}

/** The request that a text is part of; null for a text that is part of none. */
internal val LocalKitAsked = compositionLocalOf<KitAskedPlace?> { null }

/**
 * On the last line of what is decided on, where other words follow it on the
 * same card: the answer that "Use the recommended answer" sends, with other
 * answers under it. Of several, the lowest one.
 */
@Composable
internal fun Modifier.kitAskedEnd(): Modifier {
    val place = LocalKitAsked.current ?: return this
    return onGloballyPositioned(place::endsWith)
}

/**
 * The [words] that a person decides on, and under them what decides it, which
 * is told whether they were read. Where the card has only so much room
 * ([LocalKitCardRoom]) the words scroll, and the buttons stay in view. In a
 * page's own scroll nothing is cut, and the buttons come after the last word.
 * [fill] is what the card lies on or is filled with.
 */
@Composable
internal fun KitAskedCard(
    request: String,
    words: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    fill: Color = kitCardColor(),
    buttons: @Composable ColumnScope.(read: Boolean) -> Unit,
) {
    val room = LocalKitCardRoom.current
    val asked = if (room.isSpecified) rememberKitAsked(request) else null
    Column(
        Modifier.fillMaxWidth().then(if (room.isSpecified) Modifier.heightIn(max = room) else Modifier).then(modifier),
        verticalArrangement = Arrangement.spacedBy(KitSpace.s),
    ) {
        // the buttons are measured first, and the words take what is left
        if (asked != null) KitAskedWords(asked, fill, Modifier.weight(1f, fill = false), words = words) else words()
        buttons(asked == null || asked.read)
    }
}

/** The words of a request, over its buttons. They scroll by the arrow keys too. [inset] is the space around them, which scrolls with them. */
@Composable
internal fun KitAskedWords(
    asked: KitAsked<ScrollState>,
    fill: Color,
    modifier: Modifier,
    inset: Modifier = Modifier,
    gap: Dp = KitSpace.s,
    words: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.semantics { isTraversalGroup = true }) {
        // a card among them is part of the words, and has no room of its own
        CompositionLocalProvider(LocalKitAsked provides asked.place, LocalKitCardRoom provides Dp.Unspecified) {
            // a changed request is laid out anew, so that its texts and its end say again where they stand
            key(asked.place) {
                Column(
                    Modifier.kitKeyScroll(asked.scroll).onPlaced { asked.place.words = it }.then(inset),
                    verticalArrangement = Arrangement.spacedBy(gap),
                    content = words,
                )
            }
        }
        if (asked.goesOn) KitMoreBelow(asked.place, fill, Modifier.align(Alignment.BottomCenter), asked.toEnd)
    }
}

/** A page's column that is a request, over the page's foot with its buttons. One that no longer [asks] is only read, as any page. */
@Composable
internal fun KitAskedPage(asked: KitAsked<LazyListState>, modifier: Modifier = Modifier, asks: Boolean = true, content: KitColumnScope.() -> Unit) =
    KitAskedList(asked, modifier, asks) { scroll -> KitColumn(state = scroll, content = content) }

/** The same for a request that is the head of a [list], which scrolls by the state it is given. */
@Composable
internal fun KitAskedList(asked: KitAsked<LazyListState>, modifier: Modifier = Modifier, asks: Boolean = true, list: @Composable (LazyListState) -> Unit) {
    Box(modifier.fillMaxSize().semantics { isTraversalGroup = true }) {
        CompositionLocalProvider(LocalKitAsked provides asked.place) {
            key(asked.place) { list(asked.scroll) }
        }
        if (asks && asked.goesOn) KitMoreBelow(asked.place, PageBackground, Modifier.align(Alignment.BottomCenter).tabletReadableColumn(), asked.toEnd)
    }
}

/**
 * The line where a request is cut: "More below", which goes to its end. It
 * lies over the words and takes no height, so nothing moves when it goes, and
 * the text over it ends with a whole line ([KitText]). It is touched in 48dp.
 * A screen reader comes to it after the words.
 */
@Composable
private fun KitMoreBelow(place: KitAskedPlace, fill: Color, modifier: Modifier, onClick: () -> Unit) {
    DisposableEffect(place) { onDispose { place.more = null } }
    Box(
        modifier
            .fillMaxWidth()
            .semantics { traversalIndex = 1f }
            .focusRing(KitShape.small)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = KitSpace.target),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            Modifier.fillMaxWidth().onPlaced { place.more = it }.background(fill),
            horizontalArrangement = Arrangement.spacedBy(KitSpace.xs, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.approval_more_below), style = KitType.detail, color = BlueMedium)
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = BlueMedium, modifier = Modifier.size(KitSpace.l))
        }
    }
}

/** [Text] that "More below" never cuts through a line of. Where nothing is cut it is a plain one. */
@Composable
internal fun KitText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val lines = rememberKitLines()
    Text(text, modifier.kitLines(lines), color, style = style, maxLines = maxLines, overflow = overflow, onTextLayout = lines?.let { { layout: TextLayoutResult -> it.layout = layout } })
}

/** A text's lines and where it stands, where it is part of a request. */
internal class KitLines(internal val place: KitAskedPlace) {
    var layout: TextLayoutResult? = null
    internal var at: LayoutCoordinates? = null
}

@Composable
internal fun rememberKitLines(): KitLines? = LocalKitAsked.current?.let { remember(it) { KitLines(it) } }

/** The last modifier of a text, which draws no line of it that isn't whole over "More below". */
internal fun Modifier.kitLines(lines: KitLines?): Modifier {
    if (lines == null) return this
    return onPlaced { lines.at = it }.drawWithContent {
        val clear = lines.place.clear(lines.at)
        val layout = lines.layout
        if (clear == null || layout == null || size.height <= clear) {
            drawContent()
        } else {
            // the marks of a line that goes on stand beside the text (KitCodeText)
            val beside = KitSpace.m.toPx()
            val bottom = kitLinesClear(layout.lineCount, clear, layout::getLineBottom)
            clipRect(-beside, 0f, size.width + beside, bottom) { this@drawWithContent.drawContent() }
        }
    }
}
