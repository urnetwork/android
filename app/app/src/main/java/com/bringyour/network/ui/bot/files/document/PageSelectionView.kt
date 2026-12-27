package com.bringyour.network.ui.bot.files.document

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.theme.FloatingEdgeBorder
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private val HANDLE = 10.dp
private val MOUSE_SLOP = 2.dp

// near the page's edge the page moves on under the finger, this much of the distance in each frame
private const val PULL = 0.2f

/** One end of a selection as it is drawn: the cursor's line there, and whether the text is read from the right. */
internal class PageEnd(val spot: PageSpot, val line: Rect, val isRtl: Boolean)

/** The page as a finger finds it: which place is where, among the rows in sight. */
@Stable
internal class PageGround(val state: PageState, private val list: LazyListState) {
    /** How many items of the list stand before the first row. */
    var before = 0

    /** The room beside the rows, in pixels. */
    var side = 0f
    var box: LayoutCoordinates? = null

    /** An end of the selection follows a finger or a mouse. */
    var follows by mutableStateOf(false)
        private set

    /** How far the page moves on in each frame, as the finger is at its edge. */
    var pull by mutableFloatStateOf(0f)
        private set
    private var at = Offset.Zero
    private var extend: (Offset) -> Unit = {}

    private fun LazyListItemInfo.top() = (offset - list.layoutInfo.viewportStartOffset).toFloat()

    private fun itemAt(y: Float): LazyListItemInfo? {
        val rows = list.layoutInfo.visibleItemsInfo.filter { state.rows.at(it.index - before) != null }
        return rows.lastOrNull { it.top() <= y } ?: rows.firstOrNull()
    }

    /** The row under [at], null beside and between rows. */
    fun rowAt(at: Offset): PageRow? = itemAt(at.y)?.takeIf { it.top() <= at.y && at.y < it.top() + it.size }?.let { state.rows.at(it.index - before) }

    /** Whether [at] is over a row's own words, not over the box or the number before them. */
    fun isOverText(at: Offset): Boolean {
        val place = rowAt(at)?.let { state.shown.of(it.id)?.place }?.takeIf { it.isAttached } ?: return false
        val from = box?.takeIf { it.isAttached }?.localPositionOf(place, Offset.Zero) ?: return false
        return from.x <= at.x && at.x < from.x + place.size.width
    }

    /** The place nearest to [at]. */
    fun spotAt(at: Offset): PageSpot? {
        val item = itemAt(at.y) ?: return null
        val index = item.index - before
        val row = state.rows.at(index) ?: return null
        if (row.isWhole) return PageSpot(row.id, index, if (at.y < item.top() + item.size / 2f) 0 else 1, whole = true)
        val text = state.shown.of(row.id)
        val layout = text?.layout ?: return PageSpot(row.id, index, 0)
        val place = text.place?.takeIf { it.isAttached } ?: return PageSpot(row.id, index, 0)
        val from = box?.takeIf { it.isAttached } ?: return null
        val length = layout.layoutInput.text.length
        val under = item.top() + item.size <= at.y
        return PageSpot(row.id, index, if (under) length else layout.getOffsetForPosition(place.localPositionOf(from, at)).coerceIn(0, length))
    }

    /** Where [spot] is drawn, null out of sight. It moves as the page does. */
    fun endOf(spot: PageSpot): PageEnd? {
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == spot.index + before } ?: return null
        val from = box?.takeIf { it.isAttached } ?: return null
        if (spot.whole) {
            val y = item.top() + if (spot.at == 0) 0 else item.size
            val x = if (spot.at == 0) side else from.size.width - side
            return PageEnd(spot, Rect(x, y, x, y), false)
        }
        val text = state.shown.of(spot.rowId)
        val layout = text?.layout ?: return null
        val place = text.place?.takeIf { it.isAttached } ?: return null
        val at = spot.at.coerceIn(0, layout.layoutInput.text.length)
        val line = layout.getCursorRect(at)
        return PageEnd(spot, line.translate(from.localPositionOf(place, Offset.Zero)), layout.getParagraphDirection(at) == ResolvedTextDirection.Rtl)
    }

    fun follow(at: Offset, extend: (Offset) -> Unit) {
        follows = true
        this.extend = extend
        move(at)
    }

    fun move(at: Offset, edge: Float = 0f) {
        this.at = at
        val high = box?.takeIf { it.isAttached }?.size?.height ?: 0
        pull = when {
            at.y < edge -> at.y - edge
            high - edge < at.y -> at.y - (high - edge)
            else -> 0f
        } * PULL
        extend(at)
    }

    /** The page moved on under the finger. */
    fun moveOn() = extend(at)

    fun end() {
        follows = false
        pull = 0f
        extend = {}
        state.settle()
    }
}

/** What the bar over a selection does, and the keys that do the same. */
internal class PageClip(private val copy: (PageRange, after: () -> Unit) -> Unit, val paste: () -> Unit, private val state: PageState, val canEdit: Boolean) {
    fun copy() = state.chosen?.takeIf { !it.isEmpty }?.let { copy(it) {} } ?: Unit

    /** Once the clipboard has it, and if the same is selected still, it is taken out. */
    fun cut() = state.chosen?.takeIf { !it.isEmpty }?.let { range -> copy(range) { if (state.chosen == range) state.replace("") } } ?: Unit
}

@Composable
internal fun rememberPageClip(state: PageState, reads: DocumentReads, canEdit: Boolean): PageClip {
    val copy = rememberKitCopy()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(state, reads, canEdit, copy, clipboard, context) {
        PageClip(
            copy = { range, after -> scope.launch { reads.copyRows(range.start, range.end)?.let { copy("", it, false, after) } } },
            paste = {
                scope.launch {
                    val text = clipboard.getClipEntry()?.clipData?.takeIf { 0 < it.itemCount }?.getItemAt(0)?.coerceToText(context)?.toString()
                    if (!text.isNullOrEmpty()) state.replace(text)
                }
            },
            state = state,
            canEdit = canEdit,
        )
    }
}

/**
 * A long press selects a word, and more as the finger moves on, over the
 * rows' ends; with a mouse a drag does. The handles then move the ends. What
 * a table and a code block hold is selected in them; from outside they are
 * selected whole. Everything here is seen before the rows see it.
 */
internal suspend fun PointerInputScope.pageTouches(ground: PageGround, canEdit: () -> Boolean, onSelect: () -> Unit) = awaitEachGesture {
    val state = ground.state
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    val range = state.chosen
    val ends = if (range == null) emptyList() else listOfNotNull(ground.endOf(range.end), ground.endOf(range.start).takeIf { !range.isEmpty })
    val held = ends.firstOrNull { end -> (handleMiddle(end, end.spot == range?.end) - down.position).let { maxOf(abs(it.x), abs(it.y)) } <= KitSpace.target.toPx() / 2 }
    if (range != null && held != null) {
        down.consume()
        val other = if (held.spot == range.end) range.start else range.end
        // the finger is under the line it moves in
        val above = held.line.center - down.position
        return@awaitEachGesture follow(down, ground) { at -> ground.spotAt(at + above)?.let { state.choose(other, it) } }
    }
    val row = ground.rowAt(down.position)
    if (down.type == PointerType.Mouse) {
        if (!currentEvent.buttons.isPrimaryPressed || row == null) return@awaitEachGesture
        val from = ground.spotAt(down.position) ?: return@awaitEachGesture
        val typing = state.typing?.takeIf { it.place.row < 0 }
        val writesHere = state.typing?.place?.rowId == row.id
        val anchor = range?.anchor ?: typing?.let { writing ->
            state.rows.byId[writing.place.rowId]?.let { PageSpot(it.id, state.rows.indexOf(it.id), writing.value.selection.start - writing.lead, it.isWhole) }
        }
        if (currentEvent.keyboardModifiers.isShiftPressed && anchor != null && !writesHere) {
            down.consume()
            return@awaitEachGesture follow(down, ground) { at -> ground.spotAt(at)?.let { state.choose(anchor, it) } }
        }
        // a field, a table and code select their own words, until the mouse leaves them
        val hasOwn = writesHere || row.selectsInside
        if (!hasOwn && !row.isWhole && !ground.isOverText(down.position)) return@awaitEachGesture
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
            if (!change.pressed) {
                if (!canEdit()) state.unchoose()
                return@awaitEachGesture
            }
            val goes = if (hasOwn) ground.spotAt(change.position)?.rowId != row.id else MOUSE_SLOP.toPx() < (change.position - down.position).getDistance()
            if (!goes) continue
            change.consume()
            return@awaitEachGesture follow(change, ground) { at -> ground.spotAt(at)?.let { state.choose(from, it) } }
        }
    }
    var tapped = false
    val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Final)
            val change = event.changes.firstOrNull { it.id == down.id }
            tapped = change != null && !change.pressed
            // the finger went up, or it scrolls
            if (change == null || tapped || 1 < event.changes.size || (change.previousPressed && change.isConsumed)) break
            if (viewConfiguration.touchSlop < (change.position - down.position).getDistance()) break
        }
        true
    }
    if (ended != null) {
        if (tapped && !canEdit()) state.unchoose()
        return@awaitEachGesture
    }
    if (row == null || row.selectsInside) return@awaitEachGesture state.unchoose()
    val spot = ground.spotAt(down.position) ?: return@awaitEachGesture
    val word = if (row.isWhole) 0..1 else state.shown.word(row.id, spot.at)
    // where there is no word, something can be put
    if (word.first == word.last && !canEdit()) return@awaitEachGesture
    onSelect()
    val from = spot.copy(at = word.first)
    val to = spot.copy(at = word.last)
    follow(down, ground) { at ->
        val head = ground.spotAt(at)
        when {
            head == null || at == down.position -> state.choose(from, to)
            head.whole -> state.choose(if (head < from) to else from, head)
            else -> {
                val here = state.shown.word(head.rowId, head.at)
                if (head < from) state.choose(to, head.copy(at = here.first)) else state.choose(from, maxOf(to, head.copy(at = here.last)))
            }
        }
    }
}

/** Its own words are selected in it, by the system. */
private val PageRow.selectsInside: Boolean get() = kindId == Sdk.FileRowTable || (isText && isWhole)

private suspend fun AwaitPointerEventScope.follow(from: PointerInputChange, ground: PageGround, extend: (Offset) -> Unit) {
    val id: PointerId = from.id
    val edge = KitSpace.target.toPx()
    ground.follow(from.position, extend)
    try {
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == id } ?: break
            // nothing under the finger is tapped or scrolled
            change.consume()
            if (!change.pressed) break
            ground.move(change.position, edge)
        }
    } finally {
        ground.end()
    }
}

/** The middle of a handle, round and under the line. */
private fun Density.handleMiddle(end: PageEnd, isEnd: Boolean): Offset {
    val round = HANDLE.toPx()
    return Offset(end.line.left + if (isEnd != end.isRtl) round else -round, end.line.bottom + round)
}

/** A selection's handles, its bar, and the field that takes what is typed over it. */
@Composable
internal fun BoxScope.PageChosen(ground: PageGround, list: LazyListState, clip: PageClip) {
    val state = ground.state
    LaunchedEffect(ground, list) {
        snapshotFlow { sign(ground.pull) }.collectLatest {
            while (ground.pull != 0f) {
                withFrameNanos {}
                if (list.scrollBy(ground.pull) == 0f) break
                ground.moveOn()
            }
        }
    }
    OverField(state, clip.canEdit)
    val range = state.chosen ?: return
    val color = LocalTextSelectionColors.current.handleColor
    Box(
        Modifier.matchParentSize().clipToBounds().drawBehind {
            ground.endOf(range.end)?.let { drawHandle(it, isEnd = true, color) }
            if (!range.isEmpty) ground.endOf(range.start)?.let { drawHandle(it, isEnd = false, color) }
        },
    ) {
        if (!ground.follows && !list.isScrollInProgress) RangeBar(ground, range, clip)
    }
}

/** A drop under the line's end, its corner at the place. */
private fun DrawScope.drawHandle(end: PageEnd, isEnd: Boolean, color: Color) {
    val round = HANDLE.toPx()
    val middle = handleMiddle(end, isEnd)
    drawCircle(color, round, middle)
    drawRect(color, Offset(minOf(middle.x, end.line.left), end.line.bottom), Size(round, round))
}

/** What can be done to the selection, over it or under it. */
@Composable
private fun RangeBar(ground: PageGround, range: PageRange, clip: PageClip) {
    val actions = listOfNotNull(
        KitAction(stringResource(R.string.file_doc_cut)) { clip.cut() }.takeIf { clip.canEdit && !range.isEmpty },
        KitAction(stringResource(R.string.file_doc_copy)) { clip.copy() }.takeIf { !range.isEmpty },
        KitAction(stringResource(R.string.file_doc_paste)) { clip.paste() }.takeIf { clip.canEdit },
        KitAction(stringResource(R.string.file_doc_delete)) { ground.state.replace("") }.takeIf { clip.canEdit && !range.isEmpty },
    )
    if (actions.isEmpty()) return
    Surface(
        Modifier.layout { bar, room ->
            val side = KitSpace.edge.roundToPx()
            val placed = bar.measure(room.copy(minWidth = 0, minHeight = 0, maxWidth = (room.maxWidth - side * 2).coerceAtLeast(0)))
            layout(room.maxWidth, room.maxHeight) {
                placed.place(
                    barPlace(
                        ground.endOf(range.start)?.line, ground.endOf(range.end)?.line,
                        IntSize(placed.width, placed.height), IntSize(room.maxWidth, room.maxHeight),
                        side, over = KitSpace.s.roundToPx(), under = (HANDLE * 2 + KitSpace.s).roundToPx(),
                    ),
                )
            }
        },
        shape = KitShape.small,
        color = MainTintedBackgroundBase,
        border = FloatingEdgeBorder,
        shadowElevation = MenuDefaults.ShadowElevation,
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            for (action in actions) {
                Box(
                    Modifier.clickable(role = Role.Button, onClick = action.onClick).sizeIn(minWidth = KitSpace.target, minHeight = KitSpace.target).padding(horizontal = KitSpace.m),
                    contentAlignment = Alignment.Center,
                ) { Text(action.label, style = KitType.body, color = TextPrimary, maxLines = 1) }
            }
        }
    }
}

/**
 * Takes the keys while something is selected and no row is a field. If the
 * keyboard was up it stays, and its first letter goes over the selection; if
 * it wasn't, a selection that is only copied doesn't bring it.
 */
@Composable
private fun OverField(state: PageState, canEdit: Boolean) {
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val takes = state.takesOver
    LaunchedEffect(takes, state.typing == null) { if (!takes && focused && state.typing == null) focus.clearFocus() }
    // it stays until the row that is written in next has the keyboard
    if (!takes && !focused) return
    val requester = remember { FocusRequester() }
    LaunchedEffect(takes) { if (takes) requester.requestFocus() }
    BasicTextField(
        value = state.over,
        onValueChange = { state.typeOver(it) },
        // a screen reader has the bar
        modifier = Modifier.size(1.dp).clearAndSetSemantics { }.focusRequester(requester).onFocusChanged { focused = it.isFocused },
        readOnly = !canEdit || !state.overKeyboard,
        textStyle = TextStyle(color = Color.Transparent),
        cursorBrush = SolidColor(Color.Transparent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    )
}

/** The keys of a selection over rows, and those that lead there from the end of a row's field. */
internal fun pageRangeKey(event: KeyEvent, state: PageState, clip: PageClip, onAll: () -> Unit, onHead: (PageSpot) -> Unit): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val command = event.isCtrlPressed || event.isMetaPressed
    val arrow = when (event.key) {
        Key.DirectionLeft -> PageArrow.Left
        Key.DirectionRight -> PageArrow.Right
        Key.DirectionUp -> PageArrow.Up
        Key.DirectionDown -> PageArrow.Down
        Key.MoveHome -> PageArrow.LineStart
        Key.MoveEnd -> PageArrow.LineEnd
        else -> null
    }
    val range = state.chosen
    val done = { act: () -> Unit ->
        act()
        true
    }
    if (range == null) {
        val typing = state.typing?.takeIf { it.place.row < 0 } ?: return false
        val row = state.rows.byId[typing.place.rowId] ?: return false
        val selection = typing.value.selection
        if (command && event.key == Key.A && !event.isShiftPressed) return selection.max - selection.min == typing.text.length && done(onAll)
        if (arrow == null || !event.isShiftPressed) return false
        val spot = PageSpot(row.id, state.rows.indexOf(row.id), selection.end - typing.lead)
        // inside the row the selection is its field's
        val next = state.moved(spot, arrow, command)?.takeIf { it.rowId != row.id } ?: return false
        return done {
            state.choose(spot.copy(at = selection.start - typing.lead, whole = row.isWhole), next)
            state.settle()
            onHead(next)
        }
    }
    if (arrow != null && event.isShiftPressed) return done {
        state.moved(range.head, arrow, command)?.let {
            state.choose(range.anchor, it)
            state.settle()
            onHead(it)
        }
    }
    val goOn = { spot: PageSpot ->
        val row = state.rows.byId[spot.rowId]
        if (clip.canEdit && row != null && row.canEdit) state.begin(row, if (row.isWhole && spot.at == 1) row.text.length else spot.at) else state.unchoose()
    }
    if (arrow != null) return done { goOn(if (arrow == PageArrow.Left || arrow == PageArrow.Up || arrow == PageArrow.LineStart) range.start else range.end) }
    if (command) return when (event.key) {
        Key.A -> done(onAll)
        Key.C -> done { clip.copy() }
        Key.X -> clip.canEdit && done { clip.cut() }
        Key.V -> clip.canEdit && done { clip.paste() }
        else -> false
    }
    if (event.key == Key.Escape) return done { goOn(range.head) }
    if (event.key == Key.Tab) return true
    if (!clip.canEdit) return false
    if (event.key == Key.Delete) return done { state.replace("") }
    // with the keyboard up its field has these keys too
    if (state.overKeyboard) return false
    val letters = event.letters()
    return when {
        event.key == Key.Backspace -> done { state.typeOver(TextFieldValue(state.over.text.dropLast(1))) }
        event.key == Key.Enter || event.key == Key.NumPadEnter -> done { state.typeOver(if (event.isShiftPressed) LINE_BREAK.toString() else "\n") }
        else -> letters.isNotEmpty() && done { state.typeOver(letters) }
    }
}
