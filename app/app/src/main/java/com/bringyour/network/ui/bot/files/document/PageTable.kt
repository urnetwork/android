package com.bringyour.network.ui.bot.files.document

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitMenuContent
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.theme.FloatingEdgeBorder
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.TextPrimary

private val CELL_LEAST = 64.dp
private val CELL_MOST = 240.dp

/** A table in a page. Its columns are as wide as their texts ask for; a table wider than the page scrolls by itself. */
@Composable
internal fun PageTable(
    row: PageRow,
    state: PageState,
    actions: DocumentActions,
    pictures: PagePictures,
    canEdit: Boolean,
    found: FoundUi?,
    width: Dp,
    onLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cells = remember(row) { row.cells.filter { 0 < it.columnCount && it.column < row.columnCount && it.row < row.rowCount } }
    Box(modifier.horizontalScroll(rememberScrollState())) {
        Layout(content = {
            cells.forEach { cell ->
                TableCell(row, cell, state, actions, pictures, canEdit && cell.canEdit, found?.takeIf { it.row == cell.row && it.column == cell.column }, width, onLink)
            }
        }) { parts, _ ->
            val least = CELL_LEAST.roundToPx()
            val most = CELL_MOST.roundToPx()
            val widths = IntArray(row.columnCount) { least }
            cells.forEachIndexed { at, cell ->
                if (cell.columnCount == 1) widths[cell.column] = maxOf(widths[cell.column], parts[at].maxIntrinsicWidth(Constraints.Infinity).coerceAtMost(most))
            }
            val lefts = widths.runningFold(0, Int::plus)
            val across = cells.map { lefts[minOf(it.column + it.columnCount, row.columnCount)] - lefts[it.column] }
            val heights = IntArray(row.rowCount) { KitSpace.target.roundToPx() }
            cells.forEachIndexed { at, cell -> heights[cell.row] = maxOf(heights[cell.row], parts[at].minIntrinsicHeight(across[at])) }
            val tops = heights.runningFold(0, Int::plus)
            val placed = parts.mapIndexed { at, part -> part.measure(Constraints.fixed(across[at], heights[cells[at].row])) }
            layout(lefts.last(), tops.last()) {
                placed.forEachIndexed { at, part -> part.placeRelative(lefts[cells[at].column], tops[cells[at].row]) }
            }
        }
    }
}

@Composable
private fun TableCell(
    row: PageRow,
    cell: PageCell,
    state: PageState,
    actions: DocumentActions,
    pictures: PagePictures,
    canEdit: Boolean,
    found: FoundUi?,
    width: Dp,
    onLink: (String) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box(
        Modifier
            .border(KitSpace.hairline / 2, MainBorderBase)
            .then(if (!canEdit) Modifier else Modifier.onSecondClick { menu = true })
            .padding(KitSpace.s),
    ) {
        PageText(
            state = state,
            place = PagePlace(row.id, cell.row, cell.column),
            text = cell.text,
            marks = cell.marks,
            style = KitType.detail.copy(color = TextPrimary, textDirection = TextDirection.Content),
            ink = pageInk(),
            canEdit = canEdit,
            pictures = inlinePictures(cell.marks, pictures, minOf(width, CELL_MOST)),
            onLink = onLink,
            onBegin = { state.begin(row, it, cell) },
            // a tap beside a short text is for its cell too
            modifier = Modifier.fillMaxSize(),
            found = found?.let { it.start..it.end },
        )
        DropdownMenu(menu, onDismissRequest = { menu = false }, shape = KitShape.small, containerColor = MainTintedBackgroundBase, border = FloatingEdgeBorder) {
            KitMenuContent(tableActions(row, cell, state, actions)) { menu = false }
        }
    }
}

/** What can be done to a table at one of its cells. */
@Composable
internal fun tableActions(row: PageRow, cell: PageCell, state: PageState, actions: DocumentActions): List<KitAction> {
    val change = { act: () -> Unit ->
        state.flush()
        act()
    }
    return listOf(
        KitAction(stringResource(R.string.file_doc_row_above)) { change { actions.changeTableRow(row.id, cell.row, true) } },
        KitAction(stringResource(R.string.file_doc_row_below)) { change { actions.changeTableRow(row.id, cell.row + 1, true) } },
        KitAction(stringResource(R.string.file_doc_row_remove), danger = true) { change { actions.changeTableRow(row.id, cell.row, false) } },
        KitAction(stringResource(R.string.file_doc_column_before)) { change { actions.changeTableColumn(row.id, cell.column, true) } },
        KitAction(stringResource(R.string.file_doc_column_after)) { change { actions.changeTableColumn(row.id, cell.column + cell.columnCount, true) } },
        KitAction(stringResource(R.string.file_doc_column_remove), danger = true) { change { actions.changeTableColumn(row.id, cell.column, false) } },
    )
}

/** The second button of a mouse or a trackpad. */
internal fun Modifier.onSecondClick(act: () -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                event.changes.forEach { it.consume() }
                act()
            }
        }
    }
}
