package com.bringyour.network.ui.bot.files.document

import android.content.Context
import android.os.Build
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.ui.bot.files.BotFile
import com.bringyour.network.ui.bot.files.BotFileRefusal
import com.bringyour.network.ui.bot.files.changedBy
import com.bringyour.network.ui.bot.programs.bytes
import com.bringyour.network.ui.burner.LinkSheet
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSplitRow
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.delay

// how long the line stays that says why an act did nothing
private const val REFUSED_MILLIS = 6_000L

/** Where the person is in an open document, whatever it is. */
@Stable
internal class DocumentState(actions: DocumentActions) {
    val page = PageState(actions)
    val grid = GridState(actions)
    val picture = PictureState(actions)
    val pdf = PdfState(actions)

    /** What is typed and not told yet goes to the sdk: before Save, Undo, Back and as the app is left. */
    fun flush() {
        page.flush()
        grid.commit()
        pdf.flush()
    }

    /** Runs [act] once all that was typed is told. */
    fun after(act: () -> Unit) {
        flush()
        grid.once(act)
    }

    /** Ends what is begun and nothing else: a drawing that isn't put down, the form over the pages. False when nothing is. */
    fun stepBack(): Boolean {
        when {
            page.chosen != null -> page.unchoose()
            pdf.placed != null -> pdf.drop()
            pdf.notes -> pdf.notes = false
            pdf.fills -> {
                pdf.flush()
                pdf.fills = false
            }
            picture.tool != null -> picture.take(null)
            else -> return false
        }
        return true
    }
}

/** Page | Text, beside the line that says where the file stands. */
@Composable
internal fun SourceSwitch(document: DocumentUi, onShow: (source: Boolean) -> Unit) {
    val isSource = document.showsId == Sdk.FileDocumentShowsText
    SingleChoiceSegmentedButtonRow {
        listOf(R.string.file_doc_page to false, R.string.file_doc_text to true).forEachIndexed { index, (words, source) ->
            SegmentedButton(
                selected = source == isSource,
                onClick = { if (source != isSource) onShow(source) },
                shape = SegmentedButtonDefaults.itemShape(index, 2),
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                icon = {},
                label = { Text(stringResource(words), style = KitType.detail, maxLines = 1) },
            )
        }
    }
}

/** The lines under the bar: where the file stands, the switch to its text, why it can't be changed, and its copy in another app. */
@Composable
internal fun DocumentLines(document: DocumentUi, stands: String, refusal: BotFileRefusal?, actions: DocumentActions, onShow: (source: Boolean) -> Unit) {
    if (document.canShowSource) {
        KitSplitRow(start = { KitNote(stands) }, end = { SourceSwitch(document, onShow) }, modifier = Modifier.fillMaxWidth())
    } else {
        KitNote(stands)
    }
    if (document.readOnlyId.isNotEmpty()) KitNote(readOnlyWords(document.readOnlyId))
    ElsewhereLine(document, actions)
    RefusedLine(refusal)
}

/** Why the last act did nothing, for a while and read out. */
@Composable
private fun RefusedLine(refusal: BotFileRefusal?) {
    // one from before this file was drawn says nothing about it
    var last by remember { mutableStateOf(refusal) }
    var shown by remember { mutableStateOf<BotFileRefusal?>(null) }
    LaunchedEffect(refusal) {
        if (refusal == null || refusal == last) return@LaunchedEffect
        last = refusal
        shown = refusal
        delay(REFUSED_MILLIS)
        shown = null
    }
    shown?.let { KitNote(refusedWords(it.id), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, tone = KitTone.Danger) }
}

/**
 * A document between the bar and the foot. On a phone its tools are one line
 * at the foot, right over the keyboard; in a wide window the same line stands
 * under the bar. [history], Undo and Redo, stays at the line's end.
 */
@Composable
internal fun DocumentView(
    document: DocumentUi,
    file: BotFile,
    acts: Long,
    refusal: BotFileRefusal?,
    state: DocumentState,
    reads: DocumentReads,
    actions: DocumentActions,
    // the file can be changed at all
    editable: Boolean,
    onKey: (KeyEvent) -> Boolean,
    find: (@Composable () -> Unit)?,
    lines: @Composable () -> Unit,
    history: @Composable () -> Unit,
    search: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val wide = LocalWindowLayout.current.isMediumWidthOrWider
    val canEdit = editable && document.readOnlyId.isEmpty()
    val refusedAct = refusal?.act ?: 0
    // an address in the file, until the person said that it opens
    var link by remember { mutableStateOf("") }
    var linking by remember { mutableStateOf(false) }
    val pages = rememberLazyListState()
    val page = document.page
    val grid = document.grid
    val picture = document.picture
    val pdf = document.pdf
    val side = Modifier.padding(horizontal = KitSpace.edge)
    val facts = @Composable { FactsView(document, file, actions, side) }
    val styles = page != null && canEdit && (wide || state.page.place != null)
    val tools = @Composable {
        when {
            page != null && styles -> ToolLine {
                PageTools(document, page, state.page, actions) { linking = true }
                search()
            }
            grid != null && !wide && grid.sheets.isNotEmpty() -> SheetLine(grid, state.grid, actions, canEdit)
            picture != null && canEdit && !picture.needsOpening -> PictureTools(picture, state.picture, actions)
            pdf != null && canEdit -> PdfTools(pdf, state.pdf, wide)
        }
    }
    val toolBar = @Composable {
        Row(side.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) { tools() }
            history()
            // it moves with the tools of a page, and there is nothing to find in a picture
            if ((page != null && !styles) || grid != null || pdf != null) search()
        }
    }
    val focus = LocalFocusManager.current
    LaunchedEffect(canEdit) {
        if (!canEdit && state.page.place != null) {
            state.page.leave()
            focus.clearFocus()
        }
    }
    // a picture or a PDF file has nothing to write in: the keys are its own
    val root = remember { FocusRequester() }
    val takesKeys = picture != null || pdf != null
    LaunchedEffect(takesKeys) { if (takesKeys) root.requestFocus() }
    val keys = { event: KeyEvent -> onKey(event) || (page != null && canEdit && styleKey(event, page, state.page, actions) { linking = true }) }
    Column(modifier.fillMaxSize().onPreviewKeyEvent(keys).focusRequester(root).focusable(takesKeys)) {
        Column(side, verticalArrangement = Arrangement.spacedBy(KitSpace.s)) { lines() }
        if (wide) toolBar()
        val room = Modifier.weight(1f).fillMaxWidth()
        when {
            page != null -> PageView(document, page, acts, refusedAct, state.page, reads, actions, canEdit, onLink = { link = it }, room)
            grid != null -> GridView(document, grid, acts, refusedAct, state.grid, reads, actions, canEdit, room)
            picture != null -> PictureView(document, picture, acts, state.picture, reads, actions, room.then(side))
            pdf != null -> PdfView(pdf, document.found, state.pdf, pages, reads, actions, canEdit, wide, facts, room)
            else -> Box(room) { facts() }
        }
        if (pdf != null) KeptRow(document.keptIds, side)
        find?.let { Box(side) { it() } }
        if (wide && grid != null && grid.sheets.isNotEmpty()) SheetLine(grid, state.grid, actions, canEdit, side)
        if (!wide) toolBar()
    }
    if (link.isNotEmpty()) LinkSheet(link, "") { link = "" }
    if (linking && page != null) {
        AddressSheet(
            held = page.selectedLink,
            onDone = {
                linking = false
                actions.linkSelection(it)
            },
            onDismiss = { linking = false },
        )
    }
    if (pdf != null) PdfSheets(pdf, state.pdf, actions) { pages.firstVisibleItemIndex }
}

/** The keys of a page's tools. */
private fun styleKey(event: KeyEvent, page: PageUi, state: PageState, actions: DocumentActions, onLink: () -> Unit): Boolean {
    if (event.type != KeyEventType.KeyDown || !(event.isCtrlPressed || event.isMetaPressed) || !state.writes) return false
    if (event.key == Key.K && !event.isShiftPressed) {
        state.flush()
        onLink()
        return true
    }
    val kindId = when (event.key) {
        Key.B -> Sdk.FileMarkBold
        Key.I -> Sdk.FileMarkItalic
        Key.U -> Sdk.FileMarkUnderline.takeIf { page.canUnderline }
        Key.X -> Sdk.FileMarkStrike.takeIf { event.isShiftPressed }
        else -> null
    } ?: return false
    if (event.isShiftPressed != (kindId == Sdk.FileMarkStrike)) return false
    state.flush()
    actions.styleSelection(kindId, kindId !in page.styleIds)
    return true
}

/** A file that nothing here draws: what it is, how large, and who changed it last. */
@Composable
private fun FactsView(document: DocumentUi, file: BotFile, actions: DocumentActions, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val kind = remember(document.mediaType) { mediaWords(context, document.mediaType) }
    Column(modifier.padding(vertical = KitSpace.m), verticalArrangement = Arrangement.spacedBy(KitSpace.l), horizontalAlignment = Alignment.CenterHorizontally) {
        KitGroup {
            KitRow(title = kind.ifEmpty { file.path.substringAfterLast('/') }, supporting = kitFacts(bytes(document.byteCount), changedBy(file.change)))
        }
        if (document.canOpenElsewhere && document.elsewhereId != Sdk.FileElsewhereOut) {
            KitButton(KitAction(stringResource(R.string.file_doc_elsewhere)) { actions.openElsewhere() }, KitWeight.Primary, fill = true)
        }
        KeptRow(document.keptIds)
    }
}

/** A kind of file in the system's own words, "PDF document". */
private fun mediaWords(context: Context, mediaType: String): String = when {
    mediaType.isEmpty() -> ""
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> context.contentResolver.getTypeInfo(mediaType).label.toString()
    else -> mediaType
}
