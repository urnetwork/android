package com.bringyour.network.ui.bot.files.document

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitCheckBox
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.SubtleOverlay
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

// how many rows around those in sight are held, and in which steps that moves on
private const val ROWS_AROUND = 50
private const val ROWS_STEP = 25

// a page is no wider than this, in the middle of a wide window
private val PAGE_WIDTH = 760.dp
private val INDENT = KitSpace.xl
private val QUOTE = KitSpace.m
private val QUOTE_LINE = 3.dp

// the highest a picture in a line of text stands
private val INLINE_HEIGHT = 240.dp

/** The rows to hold for those from [first] to [last] in sight, of [count]. */
internal fun rowsWanted(first: Int, last: Int, count: Int): IntRange {
    val from = (first - ROWS_AROUND).coerceAtLeast(0) / ROWS_STEP * ROWS_STEP
    val end = ((last + ROWS_AROUND) / ROWS_STEP + 1) * ROWS_STEP
    return from until minOf(end, count).coerceAtLeast(from)
}

/** What makes the rows be read again: other rows, a new place for the person, an act that did nothing. */
private data class PageAsk(val revision: Long, val focusRevision: Long, val refusedAct: Long, val rows: IntRange)

/** A Markdown file or a document as a page: its rows one under the other, each a text of its own. */
@Composable
internal fun PageView(
    document: DocumentUi,
    page: PageUi,
    acts: Long,
    refusedAct: Long,
    state: PageState,
    reads: DocumentReads,
    actions: DocumentActions,
    canEdit: Boolean,
    onLink: (String) -> Unit,
    modifier: Modifier = Modifier,
    list: LazyListState = rememberLazyListState(),
) {
    val hasChanges = KEPT_CHANGES in document.keptIds
    val before = if (hasChanges) 1 else 0
    LaunchedEffect(page, acts) {
        if (state.turn(page, acts)) list.bring(page.focusRow + before)
    }
    val found = document.found
    LaunchedEffect(found?.revision) { if (found != null) list.bring(found.rowIndex + before) }
    val wanted by rememberUpdatedState { rows: IntRange -> PageAsk(document.revision, page.focusRevision, refusedAct, rows) }
    val count by rememberUpdatedState(page.rowCount)
    val inSight by remember(list, before) {
        derivedStateOf {
            val shown = list.layoutInfo.visibleItemsInfo
            rowsWanted((shown.firstOrNull()?.index ?: list.firstVisibleItemIndex) - before, (shown.lastOrNull()?.index ?: 0) - before, count)
        }
    }
    LaunchedEffect(reads, state) {
        // one read after the other: what changes meanwhile is read once more
        snapshotFlow { wanted(inSight) }.collect { ask ->
            reads.rows(ask.rows.first, ask.rows.count(), state.rows.byId)?.let { state.hold(ask.rows.first, it) }
        }
    }
    val pictures = remember(reads) { PagePictures(reads) }
    val ground = remember(state, list) { PageGround(state, list) }
    ground.before = before
    val clip = rememberPageClip(state, reads, canEdit)
    val canEditNow by rememberUpdatedState(canEdit)
    val scope = rememberCoroutineScope()
    val touch = LocalHapticFeedback.current
    val all = {
        state.flush()
        scope.launch {
            val first = reads.rows(0, 1)?.value?.firstOrNull() ?: return@launch
            val last = reads.rows(count - 1, 1)?.value?.lastOrNull() ?: return@launch
            state.choose(PageSpot(first.id, 0, 0, first.isWhole), PageSpot(last.id, count - 1, last.lastSpot, last.isWhole))
            state.settle()
        }
        Unit
    }
    BoxWithConstraints(modifier.onPreviewKeyEvent { event -> pageRangeKey(event, state, clip, all) { scope.launch { list.bring(it.index + before) } } }) {
        val side = maxOf(KitSpace.edge, (maxWidth - PAGE_WIDTH) / 2)
        val width = maxWidth - side * 2
        ground.side = with(LocalDensity.current) { side.toPx() }
        LazyColumn(
            Modifier
                .onPlaced { ground.box = it }
                .pointerInput(ground) { pageTouches(ground, { canEditNow }) { touch.performHapticFeedback(HapticFeedbackType.LongPress) } },
            state = list,
            contentPadding = PaddingValues(start = side, end = side, top = KitSpace.s, bottom = KitSpace.xl),
        ) {
            if (hasChanges) {
                item("changes") { KitNote(stringResource(R.string.file_doc_kept, keptWords(KEPT_CHANGES)), Modifier.padding(bottom = KitSpace.s)) }
            }
            items(page.rowCount, key = { state.rows.at(it)?.id ?: "wait$it" }, contentType = { state.rows.at(it)?.kindId }) { index ->
                val row = state.rows.at(index)
                if (row == null) {
                    KitSkeleton(1, lines = 1)
                } else {
                    PageRowView(row, state, actions, pictures, canEdit && row.canEdit, found?.takeIf { it.rowId == row.id }, width, onLink)
                }
            }
            item("end") {
                KeptRow(document.keptIds.filter { it != KEPT_CHANGES })
                // under the last row a tap goes on in it. A screen reader has that row itself
                Box(
                    Modifier.fillMaxWidth().height(KitSpace.target * 2).clearAndSetSemantics { }.clickable(
                        remember { MutableInteractionSource() }, indication = null, enabled = canEdit,
                    ) { state.rows.at(page.rowCount - 1)?.takeIf { it.isText && it.canEdit }?.let { state.begin(it, it.text.length) } },
                )
            }
        }
        PageChosen(ground, list, clip)
    }
}

/** What else is in the file, unchanged. */
@Composable
internal fun KeptRow(ids: List<String>, modifier: Modifier = Modifier) {
    if (ids.isEmpty()) return
    val names = ids.map { keptWords(it) }
    KitNote(stringResource(R.string.file_doc_kept, names.joinToString()), modifier.padding(vertical = KitSpace.m))
}

private suspend fun LazyListState.bring(index: Int) {
    val shown = layoutInfo
    val there = shown.visibleItemsInfo.firstOrNull { it.index == index }
    if (there == null || there.offset < 0 || shown.viewportEndOffset < there.offset + there.size) scrollToItem(index.coerceAtLeast(0))
}

@Composable
private fun PageRowView(
    row: PageRow,
    state: PageState,
    actions: DocumentActions,
    pictures: PagePictures,
    canEdit: Boolean,
    found: FoundUi?,
    width: Dp,
    onLink: (String) -> Unit,
) {
    val quoteLine = MainBorderBase
    val chosenColor = LocalTextSelectionColors.current.backgroundColor
    val space = when (row.kindId) {
        Sdk.FileRowHeading -> Modifier.padding(top = KitSpace.m, bottom = KitSpace.xs)
        // as high as its box, which a finger has to find
        Sdk.FileRowCheck -> Modifier.heightIn(min = KitSpace.target)
        // a line under it reaches up for a finger, and its last cells are no lower for that
        Sdk.FileRowTable -> Modifier.padding(vertical = KitSpace.m)
        else -> Modifier.padding(vertical = KitSpace.xs)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                repeat(row.quote) { at ->
                    val left = (QUOTE * at).toPx()
                    val line = QUOTE_LINE.toPx()
                    drawRect(quoteLine, Offset(if (layoutDirection == LayoutDirection.Ltr) left else size.width - left - line, 0f), Size(line, size.height))
                }
            }
            .padding(start = QUOTE * row.quote + INDENT * row.indent)
            .then(space)
            .drawWithContent {
                drawContent()
                if (row.isWhole && state.chosen?.within(state.rows.indexOf(row.id), 1) == 0..1) drawRect(chosenColor)
            },
    ) {
        RowMark(row, actions, canEdit)
        val inside = width - QUOTE * row.quote - INDENT * row.indent
        when (row.kindId) {
            Sdk.FileRowLine -> Chosen(row, state, canEdit) {
                // it has no words of its own to be chosen by
                val name = stringResource(R.string.file_doc_row_line)
                HorizontalDivider(Modifier.padding(vertical = KitSpace.m).semantics { contentDescription = name }, thickness = KitSpace.hairline, color = MainBorderBase)
            }
            Sdk.FileRowPicture -> Chosen(row, state, canEdit) { PictureRow(row, pictures, onLink) }
            Sdk.FileRowKept -> Chosen(row, state, canEdit) {
                KitNote(keptWords(row.keptId), Modifier.fillMaxWidth().clip(KitShape.small).background(SubtleOverlay).padding(KitSpace.s))
            }
            // its words are selected in it, a cell at a time
            Sdk.FileRowTable -> SelectionContainer(Modifier.weight(1f)) { PageTable(row, state, actions, pictures, canEdit, found, inside, onLink) }
            Sdk.FileRowCheck -> {
                // its first line stands beside the middle of the box
                val above = with(LocalDensity.current) { (KitSpace.target - KitType.body.lineHeight.toDp()) / 2 }.coerceAtLeast(0.dp)
                RowText(row, state, pictures, canEdit, found, inside, onLink, Modifier.weight(1f).padding(top = above))
            }
            else -> RowText(row, state, pictures, canEdit, found, inside, onLink, Modifier.weight(1f))
        }
    }
}

/** A list's dot, number or box, before its text. */
@Composable
private fun RowMark(row: PageRow, actions: DocumentActions, canEdit: Boolean) {
    when (row.kindId) {
        Sdk.FileRowBullet -> Text("•", Modifier.widthIn(min = INDENT), style = KitType.body, color = TextMuted)
        Sdk.FileRowNumber -> Text(row.label, Modifier.widthIn(min = INDENT).padding(end = KitSpace.xs), style = KitType.body, color = TextMuted)
        Sdk.FileRowCheck -> KitCheckBox(
            checked = row.isChecked,
            onCheckedChange = { actions.checkRow(row.id, it) },
            enabled = canEdit,
            modifier = Modifier
                .layout { box, _ ->
                    val side = KitSpace.target.roundToPx()
                    val reach = KitSpace.edge.roundToPx()
                    val placed = box.measure(Constraints.fixed(side, side))
                    // all that a finger needs, a part of it in the page's own side: the text stands close to the box
                    layout(side - reach, side) { placed.placeRelative(-reach, 0) }
                }
                .semantics { contentDescription = row.text },
        )
    }
}

/** What is no text is chosen as a whole: the tools then act on it. */
@Composable
private fun Chosen(row: PageRow, state: PageState, canEdit: Boolean, content: @Composable () -> Unit) {
    val chosen = state.place?.rowId == row.id
    Box(
        Modifier
            .fillMaxWidth()
            .clip(KitShape.small)
            .then(if (chosen) Modifier.border(KitSpace.segment, BlueMedium, KitShape.small) else Modifier)
            .clickable(enabled = canEdit) { state.begin(row, 0) }
            .semantics { onLongClick { state.chooseRow(row.id) } }
            .heightIn(min = KitSpace.target)
            .padding(KitSpace.xs),
        contentAlignment = Alignment.CenterStart,
    ) { content() }
}

/** The styles of a page's rows. The sizes of headings are those of every app. */
@Composable
internal fun rowStyle(row: PageRow): TextStyle {
    val align = alignOf(row.alignId)
    return when (row.kindId) {
        Sdk.FileRowHeading -> {
            val size = HEADING_SIZES[(row.level - 1).coerceIn(0, HEADING_SIZES.lastIndex)]
            KitType.body.copy(fontSize = size.sp, lineHeight = (size * 5 / 4).sp, fontWeight = KitType.strong, color = TextPrimary, textAlign = align, textDirection = TextDirection.Content)
        }
        Sdk.FileRowCode -> KitType.code.copy(color = TextPrimary, textDirection = TextDirection.Ltr)
        Sdk.FileRowSource -> KitType.code.copy(color = TextMuted, textDirection = TextDirection.Ltr)
        else -> KitType.body.copy(color = TextPrimary, textAlign = align, textDirection = TextDirection.Content)
    }
}

private val HEADING_SIZES = listOf(28, 24, 20, 18, 16, 16)

internal fun alignOf(id: String): TextAlign = when (id) {
    "center" -> TextAlign.Center
    "right" -> TextAlign.Right
    else -> TextAlign.Start
}

@Composable
private fun RowText(
    row: PageRow,
    state: PageState,
    pictures: PagePictures,
    canEdit: Boolean,
    found: FoundUi?,
    width: Dp,
    onLink: (String) -> Unit,
    modifier: Modifier,
) {
    val isCode = row.kindId == Sdk.FileRowCode || row.kindId == Sdk.FileRowSource
    val named = if (row.kindId == Sdk.FileRowHeading) {
        val words = rowWords(row.kindId, row.level)
        Modifier.semantics {
            heading()
            stateDescription = words
        }
    } else {
        Modifier
    }
    val text = @Composable { inner: Modifier ->
        PageText(
            state = state,
            place = PagePlace(row.id),
            text = row.text,
            marks = row.marks,
            style = rowStyle(row),
            ink = pageInk(),
            canEdit = canEdit,
            pictures = inlinePictures(row.marks, pictures, width),
            onLink = onLink,
            onBegin = { state.begin(row, it) },
            modifier = inner.then(named),
            found = found?.let { it.start..it.end },
            isCode = isCode,
        )
    }
    if (!isCode) {
        text(modifier.fillMaxWidth())
        return
    }
    Box(if (row.kindId == Sdk.FileRowCode) modifier.clip(KitShape.small).background(SubtleOverlay) else modifier) {
        Column {
            if (row.language.isNotEmpty()) {
                Text(row.language, Modifier.align(Alignment.End).padding(top = KitSpace.xs, end = KitSpace.s), style = KitType.caption, color = TextMuted, maxLines = 1)
            }
            // as wide as its longest line: it scrolls by itself, and no line is wrapped
            Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                SelectionContainer { text(Modifier.defaultMinSize(minWidth = width).padding(KitSpace.s)) }
            }
        }
    }
}

/** The pictures that stand in a text, as large as they are and no wider than the text. */
@Composable
internal fun inlinePictures(marks: List<MarkUi>, pictures: PagePictures, width: Dp): Map<String, InlinePicture> {
    val keys = remember(marks) { marks.filter { it.kindId == Sdk.FileMarkPicture && it.target.isNotEmpty() }.map { it.target }.distinct() }
    if (keys.isEmpty()) return emptyMap()
    val density = LocalDensity.current
    val held by produceState(emptyMap<String, ImageBitmap>(), keys, pictures) {
        for (key in keys) pictures.load(key)?.let { value = value + (key to it) }
    }
    return remember(held, width, density) {
        held.mapValues { (_, image) ->
            val fits = with(density) { minOf(1f, width.toPx() / (image.width * this.density), INLINE_HEIGHT.toPx() / (image.height * this.density)) } * density.density
            InlinePicture(image, IntSize((image.width * fits).roundToInt().coerceAtLeast(1), (image.height * fits).roundToInt().coerceAtLeast(1)))
        }
    }
}

/** A picture on a line of its own with its words under it. One that isn't in the file is its address, which only a tap opens. */
@Composable
private fun PictureRow(row: PageRow, pictures: PagePictures, onLink: (String) -> Unit) {
    val name = row.words.ifEmpty { stringResource(R.string.file_doc_row_picture) }
    Column(Modifier.fillMaxWidth()) {
        if (row.pictureKey.isNotEmpty()) {
            val picture by pagePicture(pictures, row.pictureKey)
            val image = picture.image
            val shape = when {
                image != null -> Modifier.widthIn(max = image.width.dp).fillMaxWidth().aspectRatio(image.width.toFloat() / image.height)
                0 < row.width && 0 < row.height -> Modifier.widthIn(max = row.width.dp).fillMaxWidth().aspectRatio(row.width.toFloat() / row.height)
                else -> Modifier.fillMaxWidth().height(KitSpace.target * 3)
            }
            when {
                image != null -> Image(image, name, shape, contentScale = ContentScale.Fit)
                // its room is kept while it is read
                picture.waits -> Box(shape.clip(KitShape.small).background(SubtleOverlay))
                else -> Unit
            }
            if (row.words.isNotEmpty() || (image == null && !picture.waits)) KitNote(name, Modifier.padding(top = KitSpace.xs))
        } else {
            Text(name, style = KitType.body, color = TextPrimary)
            if (row.target.isNotEmpty()) {
                Text(
                    row.target,
                    Modifier.clickable { onLink(row.target) }.defaultMinSize(minHeight = KitSpace.target).padding(vertical = KitSpace.s),
                    style = KitType.command.copy(fontSize = KitType.detail.fontSize),
                    color = BlueMedium,
                )
            }
        }
    }
}
