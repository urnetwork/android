package com.bringyour.network.ui.bot.files.document

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.horizontalScrollAxisRange
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitMenuContent
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.rememberKitCopy
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.ConnectShapeHover
import com.bringyour.network.ui.theme.CursorColor
import com.bringyour.network.ui.theme.FloatingEdgeBorder
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextFaint
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val CELL_NAME = KitSpace.row
private val CELL_HEIGHT = KitSpace.target
private val ROW_NAME = KitSpace.target
private val COLUMN_LEAST = KitSpace.target
private const val COLUMN_MOST = 0.6f

/** What of a sheet is read again: other cells, an act that did nothing, others in sight. */
private data class GridAsk(val revision: Long, val sheetId: Long, val refusedAct: Long, val places: List<GridPlace>)

/** A menu over the grid: at a cell, or at a row's or a column's name (the other one is -1). */
private data class GridMenuPlace(val row: Int, val column: Int, val at: IntOffset)

/**
 * A table or a sheet: the line of the chosen cell and the cells. The sheets
 * ([SheetLine]) are a line at the foot.
 * A sheet's first column is at the left in every language, as its file has it.
 */
@Composable
internal fun GridView(
    document: DocumentUi,
    grid: GridUi,
    acts: Long,
    refusedAct: Long,
    state: GridState,
    reads: DocumentReads,
    actions: DocumentActions,
    canEdit: Boolean,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(grid, acts) { state.turn(grid, acts) }
    Column(modifier) {
        CellLine(grid, state, canEdit)
        if (0 < grid.oldCount) KitNote(stringResource(R.string.file_doc_old_results), Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.xs))
        GridBody(document, grid, refusedAct, state, reads, actions, canEdit, Modifier.weight(1f).fillMaxWidth())
        KeptRow(document.keptIds, Modifier.padding(horizontal = KitSpace.edge))
    }
}

/** The chosen cell's name, and what was typed in it. */
@Composable
private fun CellLine(grid: GridUi, state: GridState, canEdit: Boolean) {
    // on the way to another cell, what stood in the last one is no beginning for what is typed
    val isShown = !state.isWaiting && grid.row == state.row && grid.column == state.column
    val input = if (isShown) grid.input else ""
    var shown by remember(state.row, state.column, input) { mutableStateOf(TextFieldValue(input, TextRange(input.length))) }
    val name = stringResource(R.string.file_doc_cell, grid.cell)
    Column(Modifier.fillMaxWidth().padding(horizontal = KitSpace.edge)) {
        Row(Modifier.heightIn(min = KitSpace.target), verticalAlignment = Alignment.CenterVertically) {
            Text(grid.cell, Modifier.widthIn(min = CELL_NAME), style = KitType.body, color = TextMuted, maxLines = 1)
            BasicTextField(
                value = state.entry?.value ?: shown,
                onValueChange = { next -> if (state.entry == null && next.text == input) shown = next else state.type(next) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = KitSpace.target)
                    .semantics { contentDescription = name }
                    .onFocusChanged {
                        state.writesLine = it.isFocused
                        if (!it.isFocused && state.entry?.inCell == false) state.commit()
                    }
                    .onPreviewKeyEvent { event ->
                        val isDown = event.type == KeyEventType.KeyDown
                        when (event.key) {
                            Key.Escape -> state.entry != null && true.also { if (isDown) state.cancel() }
                            Key.Tab -> true.also { if (isDown) state.move(if (event.isShiftPressed) Sdk.FileMoveBack else Sdk.FileMoveNext) }
                            else -> false
                        }
                    },
                readOnly = !canEdit,
                singleLine = true,
                textStyle = KitType.body.copy(color = TextPrimary, textDirection = TextDirection.Content),
                cursorBrush = SolidColor(CursorColor),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { state.move(Sdk.FileMoveBelow) }),
                decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) { field() } },
            )
        }
        if (isShown && grid.result.isNotEmpty()) KitNote("= " + grid.result, Modifier.padding(start = CELL_NAME, bottom = KitSpace.xs))
        HorizontalDivider(thickness = KitSpace.hairline, color = MainBorderBase)
    }
}

/** What every cell is drawn from. */
@Immutable
private class GridDraw(
    val grid: GridUi,
    val state: GridState,
    val measure: GridMeasure,
    val rowHeight: Dp,
    val canEdit: Boolean,
    val found: FoundUi?,
    val clip: GridClip,
) {
    fun name(row: Int, column: Int) = grid.columns.getOrNull(column)?.name.orEmpty() + (row + 1)
}

@Composable
private fun GridBody(
    document: DocumentUi,
    grid: GridUi,
    refusedAct: Long,
    state: GridState,
    reads: DocumentReads,
    actions: DocumentActions,
    canEdit: Boolean,
    modifier: Modifier,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val letter = remember(measurer, density) { measurer.measure("0", KitType.detail).size.width }
    // a finger's height on a tablet too, and more where the text is large
    val rowHeight = with(density) { maxOf(CELL_HEIGHT, KitType.detail.lineHeight.toDp() + KitSpace.m) }
    val names = with(density) { maxOf(ROW_NAME, (letter * grid.rowCount.toString().length).toDp() + KitSpace.m) }
    val list = rememberLazyListState()
    val across = remember { GridAcross() }
    val focus = remember { FocusRequester() }
    val haptic = LocalHapticFeedback.current
    var menu by remember { mutableStateOf<GridMenuPlace?>(null) }
    // while cells are selected the sheet stands still under the finger
    var selecting by remember { mutableStateOf(false) }
    val clip = gridClip(state, reads, actions, canEdit)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier) {
            val room = constraints.maxWidth - with(density) { names.roundToPx() }
            val measure = remember(grid.columns, grid.frozenColumnCount, letter, density, room) {
                val least = with(density) { COLUMN_LEAST.roundToPx() }
                val most = maxOf(least, (constraints.maxWidth * COLUMN_MOST).roundToInt())
                val pad = with(density) { (KitSpace.s * 2).roundToPx() }
                GridMeasure(grid.columns, { (it.width * letter).roundToInt().plus(pad).coerceIn(least, most) }, grid.frozenColumnCount, room)
            }
            val bodyRoom = room - measure.frozenWidth
            LaunchedEffect(measure, bodyRoom) { across.limit(measure.most(bodyRoom)) }
            val heightPx = with(density) { rowHeight.roundToPx() }
            val namesPx = with(density) { names.roundToPx() }
            val frozenRows = grid.frozenRowCount.coerceIn(0, grid.rowCount).takeIf { (it + 1) * heightPx <= constraints.maxHeight / 2 } ?: 0
            val frozenShown = (0 until frozenRows).filter { it !in state.cells.hidden }
            val top = heightPx * (1 + frozenShown.size)
            val columns by remember(measure, bodyRoom) { derivedStateOf { measure.inSight(across.offset, bodyRoom) } }
            val draw = remember(grid, state, measure, rowHeight, canEdit, document.found, clip) { GridDraw(grid, state, measure, rowHeight, canEdit, document.found, clip) }

            val ask by rememberUpdatedState {
                val shown = list.layoutInfo.visibleItemsInfo
                val rows = cellsWanted((shown.firstOrNull()?.index ?: 0) + frozenRows, (shown.lastOrNull()?.index ?: 0) + frozenRows, grid.rowCount)
                val wide = cellsWanted(columns.first.coerceAtLeast(0), columns.last.coerceAtLeast(0), measure.count)
                val areas = buildList {
                    add(GridPlace(rows.first, wide.first, rows.count(), wide.count()))
                    if (0 < frozenRows) add(GridPlace(0, wide.first, frozenRows, wide.count()))
                    if (0 < measure.frozen) add(GridPlace(rows.first, 0, rows.count(), measure.frozen))
                    if (0 < frozenRows && 0 < measure.frozen) add(GridPlace(0, 0, frozenRows, measure.frozen))
                }
                GridAsk(document.revision, grid.sheetId, refusedAct, areas)
            }
            LaunchedEffect(reads, state, list) {
                snapshotFlow { ask() }.collect { wanted -> reads.cells(wanted.places)?.let { state.hold(it.value) } }
            }
            LaunchedEffect(state.row, state.column, measure, constraints.maxHeight, grid.sheetId) {
                bringCell(state.row, state.column, measure, across, list, frozenRows, bodyRoom)
            }
            val found = document.found
            LaunchedEffect(found?.revision) {
                if (found != null && 0 <= found.row && 0 <= found.column) bringCell(found.row, found.column, measure, across, list, frozenRows, bodyRoom)
            }
            // the keys are the grid's from the start, and again once the cell that was written in is left
            val inCell = state.entry?.inCell == true
            var wasInCell by remember { mutableStateOf(true) }
            LaunchedEffect(inCell) {
                if (wasInCell && !inCell) focus.requestFocus()
                wasInCell = inCell
            }

            // -1 for the names
            val rowAt = { y: Float ->
                when {
                    y < heightPx -> -1
                    y < top -> frozenShown[((y - heightPx) / heightPx).toInt().coerceIn(0, frozenShown.lastIndex)]
                    else -> list.layoutInfo.visibleItemsInfo.lastOrNull { 0 < it.size && it.offset <= y - top }?.let { it.index + frozenRows } ?: -1
                }
            }
            val columnAt = { x: Float ->
                when {
                    x < namesPx -> -1
                    x < namesPx + measure.frozenWidth -> measure.at(x - namesPx)
                    else -> measure.at(x - namesPx + across.offset)
                }
            }
            val touch by rememberUpdatedState(GridTouch(rowAt, columnAt, state, grid, canEdit, onMenu = { menu = it }, onFocus = { focus.requestFocus() }))

            Column(
                Modifier
                    .fillMaxSize()
                    .focusRequester(focus)
                    .onPreviewKeyEvent { gridKey(it, state, grid, canEdit, clip, actions) }
                    .focusable()
                    .scrollable(across.scroll, Orientation.Horizontal, enabled = !selecting)
                    .semantics { horizontalScrollAxisRange = ScrollAxisRange({ across.offset }, { across.most }) }
                    .pointerInput(Unit) {
                        gridTouches({ touch }) { on ->
                            selecting = on
                            if (on) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    },
            ) {
                Row(Modifier.requiredHeight(rowHeight)) {
                    Box(Modifier.width(names).fillMaxHeight().background(PageBackground).cellLines(MainBorderBase))
                    Cells(draw, across, columns) { column, cell -> ColumnName(draw, column, actions, cell) }
                }
                frozenShown.forEach { row -> key(row) { GridRowView(draw, row, names, across, columns, actions) } }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, userScrollEnabled = !selecting) {
                    items(grid.rowCount - frozenRows, contentType = { "row" }) { index ->
                        val row = index + frozenRows
                        if (row !in state.cells.hidden) GridRowView(draw, row, names, across, columns, actions)
                    }
                }
            }
            WideCells(draw, across, list, namesPx, heightPx, top, frozenRows)
            menu?.let { place ->
                Box(Modifier.offset { place.at }) {
                    DropdownMenu(true, onDismissRequest = { menu = null }, shape = KitShape.small, containerColor = MainTintedBackgroundBase, border = FloatingEdgeBorder) {
                        val items = when {
                            place.row < 0 -> columnActions(grid, state, place.column, actions)
                            place.column < 0 -> rowActions(grid, state, place.row, actions)
                            else -> clip.actions()
                        }
                        KitMenuContent(items) { menu = null }
                    }
                }
            }
        }
    }
}

/** A row: its number, the columns that stay, and those in sight. */
@Composable
private fun GridRowView(draw: GridDraw, row: Int, names: Dp, across: GridAcross, columns: IntRange, actions: DocumentActions) {
    Row(Modifier.requiredHeight(draw.rowHeight)) {
        RowName(draw, row, actions, Modifier.width(names).fillMaxHeight())
        Cells(draw, across, columns) { column, cell -> SheetCell(draw, row, column, cell) }
    }
}

/** The cells of a line: those that stay, and those in sight, which move with [across]. */
@Composable
private fun Cells(draw: GridDraw, across: GridAcross, columns: IntRange, cell: @Composable (column: Int, modifier: Modifier) -> Unit) {
    val density = LocalDensity.current
    val measure = draw.measure
    if (0 < measure.frozen) {
        Row(Modifier.fillMaxHeight()) {
            for (column in 0 until measure.frozen) {
                if (0 < measure.width(column)) key(column) { cell(column, Modifier.width(with(density) { measure.width(column).toDp() }).fillMaxHeight()) }
            }
        }
    }
    Box(Modifier.fillMaxSize().clipToBounds()) {
        for (column in columns) {
            if (measure.width(column) == 0) continue
            key(column) {
                cell(
                    column,
                    Modifier
                        .offset { IntOffset(measure.start(column) - measure.frozenWidth - across.offset.roundToInt(), 0) }
                        .width(with(density) { measure.width(column).toDp() })
                        .fillMaxHeight(),
                )
            }
        }
    }
}

private fun Modifier.cellLines(line: Color) = drawBehind {
    val wide = KitSpace.hairline.toPx()
    drawLine(line, Offset(size.width - wide / 2, 0f), Offset(size.width - wide / 2, size.height), wide)
    drawLine(line, Offset(0f, size.height - wide / 2), Offset(size.width, size.height - wide / 2), wide)
}

@Composable
private fun ColumnName(draw: GridDraw, column: Int, actions: DocumentActions, modifier: Modifier) {
    val range = draw.state.range
    val chosen = column in range.column until range.column + range.columnCount
    Name(draw.grid.columns[column].name, chosen, columnActions(draw.grid, draw.state, column, actions), modifier) {
        draw.state.choose(0, column)
        draw.state.extendTo((draw.grid.filledRowCount - 1).coerceAtLeast(0), column)
    }
}

@Composable
private fun RowName(draw: GridDraw, row: Int, actions: DocumentActions, modifier: Modifier) {
    val range = draw.state.range
    val chosen = row in range.row until range.row + range.rowCount
    Name((row + 1).toString(), chosen, rowActions(draw.grid, draw.state, row, actions), modifier) {
        draw.state.choose(row, 0)
        draw.state.extendTo(row, (draw.grid.filledColumnCount - 1).coerceAtLeast(0))
    }
}

/** A row's or a column's name. Its menu is a long press, a second click, or the screen reader's actions. */
@Composable
private fun Name(text: String, chosen: Boolean, menu: List<KitAction>, modifier: Modifier, onChoose: () -> Unit) {
    Box(
        modifier
            .background(if (chosen) ConnectShapeHover else PageBackground)
            .cellLines(MainBorderBase)
            .clearAndSetSemantics {
                contentDescription = text
                selected = chosen
                onClick {
                    onChoose()
                    true
                }
                customActions = menu.map(::spoken)
            },
        contentAlignment = Alignment.Center,
    ) { Text(text, style = KitType.caption, color = if (chosen) TextPrimary else TextMuted, maxLines = 1) }
}

/** An entry of a menu as a screen reader offers it. */
private fun spoken(action: KitAction) = CustomAccessibilityAction(action.label) {
    action.onClick()
    true
}

@Composable
private fun SheetCell(draw: GridDraw, row: Int, column: Int, modifier: Modifier) {
    val cell = draw.state.cells.at(row, column)
    // what stands over several cells is drawn over them all (WideCells)
    if (cell != null && (cell.rowCount != 1 || cell.columnCount != 1)) {
        Box(modifier.cellLines(MainBorderBase))
    } else {
        CellBox(draw, row, column, cell, modifier)
    }
}

@Composable
private fun CellBox(draw: GridDraw, row: Int, column: Int, cell: GridCell?, modifier: Modifier) {
    val state = draw.state
    val range = state.range
    val chosen = row == state.row && column == state.column
    val inRange = row in range.row until range.row + range.rowCount && column in range.column until range.column + range.columnCount
    val found = draw.found?.let { it.row == row && it.column == column } == true
    val ground = when {
        found -> pageInk().found
        inRange && !chosen -> ConnectShapeHover
        else -> PageBackground
    }
    val box = modifier.background(ground).cellLines(MainBorderBase).then(if (chosen) Modifier.border(KitSpace.segment, BlueMedium) else Modifier)
    val entry = state.entry?.takeIf { it.inCell && !it.floating && chosen }
    if (entry != null) {
        CellField(state, entry, draw.name(row, column), box)
        return
    }
    val name = draw.name(row, column)
    val text = cell?.text.orEmpty()
    val dot = TextFaint
    Box(
        box
            .then(if (cell?.isOld != true) Modifier else Modifier.drawBehind { drawCircle(dot, KitSpace.segment.toPx(), Offset(KitSpace.xs.toPx() * 1.5f, KitSpace.xs.toPx() * 1.5f)) })
            .clearAndSetSemantics {
                contentDescription = if (text.isEmpty()) name else listOf(name, text).joinToString(", ")
                selected = chosen
                onClick {
                    state.choose(row, column)
                    true
                }
                if (chosen) customActions = draw.clip.actions().map(::spoken)
            }
            .padding(horizontal = KitSpace.s),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (cell == null || text.isEmpty()) return@Box
        Text(
            text,
            Modifier.fillMaxWidth(),
            style = KitType.detail.copy(textDirection = TextDirection.Content),
            color = when {
                cell.isError -> TextDanger
                cell.isOld -> TextMuted
                else -> TextPrimary
            },
            fontWeight = if (cell.isBold) KitType.strong else null,
            fontStyle = if (cell.isItalic) FontStyle.Italic else null,
            // a sheet is laid out from the left in every language, its texts by their own
            textAlign = if (cell.alignId.isEmpty()) TextAlign.Start else alignOf(cell.alignId),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The chosen cell as a field: typing on a keyboard writes in it. */
@Composable
private fun CellField(state: GridState, entry: GridEntry, name: String, modifier: Modifier) {
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(entry) { requester.requestFocus() }
    BasicTextField(
        value = entry.value,
        onValueChange = { entry.value = it },
        modifier = modifier
            .focusRequester(requester)
            .onFocusChanged {
                if (focused && !it.isFocused && state.entry === entry) state.commit()
                focused = it.isFocused
                entry.focused = it.isFocused
            }
            .semantics { contentDescription = name }
            .padding(horizontal = KitSpace.s),
        singleLine = true,
        textStyle = KitType.detail.copy(color = TextPrimary, textDirection = TextDirection.Content),
        cursorBrush = SolidColor(CursorColor),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { state.move(Sdk.FileMoveBelow) }),
        decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) { field() } },
    )
}

/**
 * The cells that stand over others, over all of them: in four parts, since
 * the frozen rows and columns stay where they are. They take no touch; what
 * lies under them does, and the sdk knows whose place that is.
 */
@Composable
private fun BoxScope.WideCells(draw: GridDraw, across: GridAcross, list: LazyListState, names: Int, rowHeight: Int, top: Int, frozenRows: Int) {
    val wide = draw.state.cells.wide
    if (wide.isEmpty()) return
    val density = LocalDensity.current
    val measure = draw.measure
    val hidden = draw.state.cells.hidden
    val rows = { from: Int, until: Int -> (from until until).count { it !in hidden } }
    for (staysDown in listOf(false, true)) {
        for (staysAcross in listOf(false, true)) {
            val cells = wide.filter { (it.row < frozenRows) == staysDown && (it.column < measure.frozen) == staysAcross }
            if (cells.isEmpty()) continue
            val left = names + if (staysAcross) 0 else measure.frozenWidth
            val over = if (staysDown) rowHeight else top
            Box(Modifier.matchParentSize()) {
                Box(
                    Modifier
                        .padding(start = with(density) { left.toDp() }, top = with(density) { over.toDp() })
                        .then(if (staysAcross) Modifier.width(with(density) { measure.frozenWidth.toDp() }) else Modifier.fillMaxWidth())
                        .then(if (staysDown) Modifier.requiredHeight(with(density) { (top - rowHeight).toDp() }) else Modifier.fillMaxHeight())
                        .clipToBounds(),
                ) {
                    for (cell in cells) key(cell.row, cell.column) {
                        val width = measure.width(cell.column, cell.columnCount)
                        val height = rows(cell.row, cell.row + cell.rowCount) * rowHeight
                        CellBox(
                            draw, cell.row, cell.column, cell,
                            Modifier
                                .offset {
                                    val x = measure.start(cell.column) - if (staysAcross) 0 else measure.frozenWidth + across.offset.roundToInt()
                                    val y = if (staysDown) {
                                        rows(0, cell.row) * rowHeight
                                    } else {
                                        val first = list.firstVisibleItemIndex + frozenRows
                                        val from = if (first <= cell.row) rows(first, cell.row) else -rows(cell.row, first)
                                        from * rowHeight - list.firstVisibleItemScrollOffset
                                    }
                                    IntOffset(x, y)
                                }
                                .size(with(density) { width.toDp() }, with(density) { height.toDp() }),
                        )
                    }
                }
            }
        }
    }
}

/** What the grid's touches need to know of it as it is drawn now. */
private class GridTouch(
    val rowAt: (Float) -> Int,
    val columnAt: (Float) -> Int,
    val state: GridState,
    val grid: GridUi,
    val canEdit: Boolean,
    val onMenu: (GridMenuPlace) -> Unit,
    val onFocus: () -> Unit,
) {
    fun choose(row: Int, column: Int, extend: Boolean) {
        when {
            row < 0 && column < 0 -> return
            row < 0 -> {
                state.choose(0, column)
                state.extendTo((grid.filledRowCount - 1).coerceAtLeast(0), column)
            }
            column < 0 -> {
                state.choose(row, 0)
                state.extendTo(row, (grid.filledColumnCount - 1).coerceAtLeast(0))
            }
            extend -> state.extendTo(row, column)
            else -> state.choose(row, column)
        }
    }

    fun isSelected(row: Int, column: Int): Boolean {
        val range = state.range
        val rowIn = row in range.row until range.row + range.rowCount
        val columnIn = column in range.column until range.column + range.columnCount
        return when {
            // a name is chosen with its whole row or column: a chosen row holds no column, though it crosses each
            row < 0 -> columnIn && range.row == 0 && grid.filledRowCount <= range.rowCount
            column < 0 -> rowIn && range.column == 0 && grid.filledColumnCount <= range.columnCount
            else -> rowIn && columnIn
        }
    }

    fun menu(row: Int, column: Int, at: Offset) {
        if (!isSelected(row, column)) choose(row, column, extend = false)
        if (0 <= row || 0 <= column) onMenu(GridMenuPlace(row, column, IntOffset(at.x.roundToInt(), at.y.roundToInt())))
    }
}

/**
 * A tap chooses. A long press selects, and more cells as the finger moves on;
 * then the menu opens for them. With a mouse a drag selects, the second
 * button opens the menu, and a double click writes in the cell.
 */
private suspend fun PointerInputScope.gridTouches(touch: () -> GridTouch, onSelecting: (Boolean) -> Unit) {
    var lastUp = 0L
    var lastCell = -1 to -1
    awaitEachGesture {
        val down = awaitFirstDown()
        val now = touch()
        val row = now.rowAt(down.position.y)
        val column = now.columnAt(down.position.x)
        val inCells = 0 <= row && 0 <= column
        val extend = { at: Offset ->
            val toRow = now.rowAt(at.y)
            val toColumn = now.columnAt(at.x)
            if (0 <= toRow && 0 <= toColumn) now.state.extendTo(toRow, toColumn)
        }
        val chosen = {
            if (!now.state.writesLine) now.onFocus()
            now.choose(row, column, extend = inCells && currentEvent.keyboardModifiers.isShiftPressed)
        }
        val twice = { at: Long ->
            // a second click on the same cell
            val again = inCells && now.canEdit && lastCell == row to column && at - lastUp < viewConfiguration.doubleTapTimeoutMillis
            lastUp = at
            lastCell = row to column
            again
        }
        if (down.type == PointerType.Mouse) {
            down.consume()
            if (currentEvent.buttons.isSecondaryPressed) return@awaitEachGesture now.menu(row, column, down.position)
            chosen()
            if (inCells) drag(down.id) { change ->
                extend(change.position)
                change.consume()
            }
            if (twice(down.uptimeMillis)) now.state.write()
            return@awaitEachGesture
        }
        val press = awaitLongPressOrCancellation(down.id)
        if (press == null) {
            // the finger went up again, and no scroll took it
            val up = currentEvent.changes.firstOrNull { it.id == down.id }?.takeIf { it.changedToUp() } ?: return@awaitEachGesture
            up.consume()
            chosen()
            if (twice(up.uptimeMillis)) now.state.write()
            return@awaitEachGesture
        }
        if (inCells && !now.isSelected(row, column)) now.choose(row, column, extend = false)
        onSelecting(inCells)
        try {
            var at = press.position
            if (inCells) drag(press.id) { change ->
                at = change.position
                extend(at)
                change.consume()
            }
            now.menu(if (inCells) now.state.row else row, if (inCells) now.state.column else column, at)
        } finally {
            onSelecting(false)
        }
    }
}

private fun gridKey(event: KeyEvent, state: GridState, grid: GridUi, canEdit: Boolean, clip: GridClip, actions: DocumentActions): Boolean {
    val entry = state.entry
    val isDown = event.type == KeyEventType.KeyDown
    val shift = event.isShiftPressed
    val letters = event.letters()
    val done = { act: () -> Unit ->
        if (isDown) act()
        true
    }
    if (entry != null) {
        if (!entry.inCell) return false
        return when (event.key) {
            Key.Enter, Key.NumPadEnter -> done { state.move(if (shift) Sdk.FileMoveUp else Sdk.FileMoveBelow) }
            Key.Tab -> done { state.move(if (shift) Sdk.FileMoveBack else Sdk.FileMoveNext) }
            Key.Escape -> done { state.cancel() }
            // the field isn't there yet: what is typed fast waits in it
            else -> !entry.focused && letters.isNotEmpty() && done { entry.append(letters) }
        }
    }
    if (event.isCtrlPressed || event.isMetaPressed) {
        return when (event.key) {
            Key.C -> done { clip.copy() }
            Key.X -> canEdit && done { clip.copy { actions.clearCells(state.range) } }
            Key.V -> canEdit && done { clip.paste() }
            else -> false
        }
    }
    val arrow = when (event.key) {
        Key.DirectionUp -> GridArrow.Up
        Key.DirectionDown -> GridArrow.Down
        Key.DirectionLeft -> GridArrow.Left
        Key.DirectionRight -> GridArrow.Right
        else -> null
    }
    if (arrow != null) return done { if (shift) state.extendBy(arrow.rows, arrow.columns, grid) else state.move(arrow.directionId) }
    return when (event.key) {
        Key.Tab -> done { state.move(if (shift) Sdk.FileMoveBack else Sdk.FileMoveNext) }
        Key.Enter, Key.NumPadEnter -> done { state.move(if (shift) Sdk.FileMoveUp else Sdk.FileMoveBelow) }
        Key.Delete, Key.Backspace -> canEdit && done { actions.clearCells(state.range) }
        Key.F2 -> canEdit && done { state.write() }
        Key.Escape -> if (isDown) state.narrow() else false
        else -> canEdit && letters.isNotEmpty() && done { state.write(typed = letters) }
    }
}

/** What a key writes, "" for one that writes nothing. */
internal fun KeyEvent.letters(): String {
    val letter = utf16CodePoint
    return if (isCtrlPressed || isMetaPressed || isAltPressed || letter == 0 || Character.isISOControl(letter)) "" else String(Character.toChars(letter))
}

/** What can be done to a row of the sheet, or to all that are selected with it. */
@Composable
private fun rowActions(grid: GridUi, state: GridState, row: Int, actions: DocumentActions): List<KitAction> {
    if (!grid.canChangeRows) return emptyList()
    val range = state.range
    val (from, count) = if (row in range.row until range.row + range.rowCount) range.row to range.rowCount else row to 1
    return lineActions(R.string.file_doc_row_above, R.string.file_doc_row_below, R.string.file_doc_row_remove, state, from, count, actions::changeRows)
}

@Composable
private fun columnActions(grid: GridUi, state: GridState, column: Int, actions: DocumentActions): List<KitAction> {
    if (!grid.canChangeColumns) return emptyList()
    val range = state.range
    val (from, count) = if (column in range.column until range.column + range.columnCount) range.column to range.columnCount else column to 1
    return lineActions(R.string.file_doc_column_before, R.string.file_doc_column_after, R.string.file_doc_column_remove, state, from, count, actions::changeColumns)
}

@Composable
private fun lineActions(before: Int, after: Int, remove: Int, state: GridState, from: Int, count: Int, change: (Int, Int, Boolean) -> Unit) = listOf(
    KitAction(stringResource(before)) {
        state.commit()
        change(from, count, true)
    },
    KitAction(stringResource(after)) {
        state.commit()
        change(from + count, count, true)
    },
    KitAction(stringResource(remove), danger = true) {
        state.commit()
        change(from, count, false)
    },
)

/** Copies the selected cells, and pastes from the chosen one on. The sdk writes and reads the text. */
private class GridClip(val copy: (after: () -> Unit) -> Unit, val paste: () -> Unit, val clear: () -> Unit, val canEdit: Boolean, val words: List<String>) {
    fun copy() = copy {}

    fun actions(): List<KitAction> = listOfNotNull(
        KitAction(words[0]) { copy() },
        KitAction(words[1], onClick = paste).takeIf { canEdit },
        KitAction(words[2], onClick = clear).takeIf { canEdit },
    )
}

@Composable
private fun gridClip(state: GridState, reads: DocumentReads, actions: DocumentActions, canEdit: Boolean): GridClip {
    val copy = rememberKitCopy()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val words = listOf(stringResource(R.string.file_doc_copy), stringResource(R.string.file_doc_paste), stringResource(R.string.file_doc_clear))
    return remember(state, reads, actions, canEdit, copy, clipboard, words) {
        GridClip(
            copy = { after ->
                state.commit()
                val range = state.range
                scope.launch { reads.copyCells(range)?.let { copy("", it, false, after) } }
            },
            paste = {
                val range = state.range
                scope.launch {
                    val text = clipboard.getClipEntry()?.clipData?.takeIf { 0 < it.itemCount }?.getItemAt(0)?.coerceToText(context)?.toString()
                    if (!text.isNullOrEmpty()) actions.pasteCells(range.row, range.column, text)
                }
            },
            clear = { actions.clearCells(state.range) },
            canEdit = canEdit,
            words = words,
        )
    }
}

/** The sheets of a workbook, one line that scrolls sideways. */
@Composable
internal fun SheetLine(grid: GridUi, state: GridState, actions: DocumentActions, canEdit: Boolean, modifier: Modifier = Modifier) {
    var renaming by remember { mutableStateOf<SheetUi?>(null) }
    var removing by remember { mutableStateOf<SheetUi?>(null) }
    var adding by remember { mutableStateOf(false) }
    val canChange = canEdit && grid.canChangeSheets
    LazyRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(KitSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(grid.sheets, key = { it.id }) { sheet ->
            var menu by remember { mutableStateOf(false) }
            val chosen = sheet.id == grid.sheetId
            Box {
                Box(
                    Modifier
                        .sizeIn(minWidth = KitSpace.target, minHeight = KitSpace.target)
                        .padding(vertical = KitSpace.xs)
                        .clip(KitShape.small)
                        .background(if (chosen) ConnectShapeHover else Color.Transparent)
                        .then(if (canChange) Modifier.onSecondClick { menu = true } else Modifier)
                        .combinedClickable(role = Role.Tab, onLongClick = if (canChange) ({ menu = true }) else null) {
                            state.commit()
                            if (!chosen) actions.chooseSheet(sheet.id)
                        }
                        .semantics { selected = chosen }
                        .padding(horizontal = KitSpace.m, vertical = KitSpace.s),
                    contentAlignment = Alignment.Center,
                ) { Text(sheet.name, style = KitType.detail, color = if (chosen) TextPrimary else TextMuted, maxLines = 1) }
                DropdownMenu(menu, onDismissRequest = { menu = false }, shape = KitShape.small, containerColor = MainTintedBackgroundBase, border = FloatingEdgeBorder) {
                    KitMenuContent(
                        listOf(
                            KitAction(stringResource(R.string.file_doc_sheet_rename)) { renaming = sheet },
                            KitAction(stringResource(R.string.file_doc_sheet_remove), danger = true) { removing = sheet },
                        ),
                    ) { menu = false }
                }
            }
        }
        if (canChange) item("add") { Tool(Icons.Filled.Add, stringResource(R.string.file_doc_sheet_add)) { adding = true } }
    }
    if (adding) {
        TextSheet(
            title = stringResource(R.string.file_doc_sheet_add),
            label = stringResource(R.string.file_doc_sheet_name),
            held = "",
            onDone = {
                adding = false
                state.commit()
                actions.addSheet(it)
            },
            onDismiss = { adding = false },
        )
    }
    renaming?.let { sheet ->
        TextSheet(
            title = stringResource(R.string.file_doc_sheet_rename),
            label = stringResource(R.string.file_doc_sheet_name),
            held = sheet.name,
            onDone = {
                renaming = null
                actions.renameSheet(sheet.id, it)
            },
            onDismiss = { renaming = null },
        )
    }
    removing?.let { sheet ->
        KitConfirm(
            title = stringResource(R.string.file_doc_sheet_remove_title, sheet.name),
            body = stringResource(R.string.file_doc_sheet_remove_body),
            confirm = KitAction(stringResource(R.string.file_doc_sheet_remove), danger = true) {
                removing = null
                actions.removeSheet(sheet.id)
            },
            onDismiss = { removing = null },
        )
    }
}
