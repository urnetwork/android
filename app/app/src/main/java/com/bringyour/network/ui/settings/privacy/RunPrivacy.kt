package com.bringyour.network.ui.settings.privacy

import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.TabStopSpan
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTabText
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.TAB_COLUMNS
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.writtenText
import com.bringyour.sdk.SidecarPrivacyPreview
import java.nio.CharBuffer
import kotlin.math.roundToInt

/** The menu acts on this run's visible text, never on what was copied. */
private val LocalPrivacyAction = staticCompositionLocalOf<((ByteArray) -> Unit)?> { null }

/** Gives the texts in [content] Redact beside Copy; [select] gets the bytes that are selected. */
@Composable
internal fun RunSelection(select: ((ByteArray) -> Unit)?, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPrivacyAction provides select, content = content)
}

/** The page that erases the message whose text this is, null for one that the record doesn't have. */
private val LocalRunErase = compositionLocalOf<(() -> Unit)?> { null }

/** Gives the text in [content] Erase beside Copy, over the whole message and not over what is selected of it. */
@Composable
internal fun RunErase(erase: (() -> Unit)?, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalRunErase provides erase, content = content)
}

/**
 * The secrets that were found in [run] (T38), for as long as it shows: Redact
 * is offered on its texts (T39), and [content] gets the card of its open
 * questions, null for none. Nothing waits on it, so it interrupts nothing.
 */
@Composable
internal fun RunPrivacy(
    run: String,
    runName: String,
    openPrivacy: (() -> Unit)?,
    model: PrivateScreens = hiltViewModel(key = "private-run"),
    content: @Composable (card: (@Composable () -> Unit)?) -> Unit,
) {
    if (run.isNotEmpty()) {
        LifecycleResumeEffect(model, run) {
            model.show(run = run)
            onPauseOrDispose { model.hide() }
        }
    }
    val reading by model.reading.collectAsStateWithLifecycle()
    // what is still there of the run before it doesn't show
    val displayed = reading?.takeIf { run.isNotEmpty() && it.privacy?.run == run }
    val ui = displayed?.page
    val preview = remember(displayed) { displayed?.privacy?.preview?.toUi() }
    val decide: (PrivacyEntry, Boolean, Boolean) -> Unit = { entry, keep, all ->
        if (displayed != null) model.decide(displayed, entry.index, keep, all)
    }
    val says = ui != null && (ui.entries.any { it.canKeep } || ui.saysRedacted)
    RunSelection(if (displayed == null) null else ({ bytes -> model.preview(displayed, bytes) })) {
        content(if (ui == null || !says) null else ({ RunPrivacyCard(ui, run, runName, decide, openPrivacy) }))
    }
    if (displayed != null && ui != null && preview != null) {
        PrivacyPreviewDialog(ui, preview, onDecide = { model.confirm(displayed, it) })
    }
}

/** One line in the run, which opens to a question for each value, after what a redaction just made does not reach. */
@Composable
internal fun RunPrivacyCard(
    ui: PrivacyUi,
    run: String,
    runName: String,
    onDecide: (PrivacyEntry, keep: Boolean, all: Boolean) -> Unit,
    openPrivacy: (() -> Unit)?,
) {
    var open by remember(run) { mutableStateOf(false) }
    val asked = ui.entries.filter { it.canKeep }
    val title = if (runName.isEmpty()) stringResource(R.string.private_questions, asked.size) else {
        pluralStringResource(R.plurals.private_run_questions, asked.size, asked.size, runName)
    }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        redactedWords(ui).forEach { KitNote(it) }
        if (asked.isEmpty()) return@Column
        KitGroup { KitRow(title = title, titleLines = KIT_WHOLE, end = if (open) KitEnd.None else KitEnd.Go(), onClick = { open = !open }) }
        if (!open) return@Column
        asked.forEach { PrivacyQuestion(it, onDecide) }
        asked.firstNotNullOfOrNull { privacyNote(it.noteId) }?.let { KitNote(it) }
        if (ui.deviceOnly) KitNote(stringResource(R.string.private_local))
        if (openPrivacy != null) KitButton(KitAction(stringResource(R.string.private_title), onClick = openPrivacy), KitWeight.Text)
    }
}

/** The question for one value. Only what the sdk offers for it can be answered, and nothing while an answer is on its way. */
@Composable
private fun PrivacyQuestion(entry: PrivacyEntry, onDecide: (PrivacyEntry, keep: Boolean, all: Boolean) -> Unit) {
    val kind = entry.kind.ifEmpty { stringResource(R.string.private_secret) }
    val tail = if (entry.tail.isEmpty()) null else stringResource(R.string.private_ends, pageAddress(entry.tail))
    KitAttention(
        title = kitFacts(kind, tail).orEmpty(),
        body = (listOfNotNull(kitFacts(stringResource(R.string.private_found_at), pageTime(entry.firstSeenMillis))) + entry.copies.words()).joinToString("\n"),
        command = entry.maskedContext.ifEmpty { null },
        actions = buildList {
            if (entry.canRedact) {
                val recommended = if (entry.recommended) stringResource(R.string.private_recommended) else null
                add(KitAction(kitFacts(stringResource(R.string.private_redact), recommended).orEmpty()) { onDecide(entry, false, false) })
            }
            if (entry.canKeep) add(KitAction(stringResource(R.string.private_keep)) { onDecide(entry, true, false) })
            if (entry.canRedactAll) add(KitAction(stringResource(R.string.private_redact_all)) { onDecide(entry, false, true) })
        },
    )
}

/** Each place it went as it was, with the advice to replace it: a redaction does not reach there. */
@Composable
internal fun List<PriorCopy>.words(): List<String> = map { copy ->
    listOfNotNull(
        kitFacts(*copy.who.toTypedArray(), protectionWords(copy.label), pageTime(copy.atMillis))?.let { stringResource(R.string.private_already_sent, it) },
        if (copy.rotate) stringResource(R.string.private_sent) else null,
    ).joinToString("\n")
}

/** What a redaction just made does not reach (T39): what left the history before it, the exports that hold it, and who was sent the value. */
@Composable
internal fun redactedWords(ui: PrivacyUi): List<String> = listOfNotNull(
    if (ui.neverLeft) stringResource(R.string.private_never_left) else null,
    if (ui.unreached) stringResource(R.string.private_unreached) else null,
    if (0 < ui.exportCount) pluralStringResource(R.plurals.private_exports_hold, ui.exportCount, ui.exportCount) else null,
) + ui.copies.words()

/** What a redaction of the selected text would reach (T39). */
@Immutable
internal data class PrivacyPreview(
    val placeCount: Long,
    val runCount: Long,
    val exportCount: Long,
    val complete: Boolean,
    // the memory's notes, the threads and the other records that have it
    val noteCount: Long = 0,
    val threadCount: Long = 0,
    val otherCount: Long = 0,
    // those that have it in the name of a file
    val repositories: List<String> = emptyList(),
    val copies: List<PriorCopy> = emptyList(),
    // what redacting it leaves as it is, an Sdk.SidecarPrivacyNote*
    val noteId: String = "",
    // nothing on record says that it left the person's devices in the clear, or could have
    val neverLeft: Boolean = false,
)

private fun SidecarPrivacyPreview.toUi(): PrivacyPreview {
    val names = fileRepositories
    val sent = caveats
    return PrivacyPreview(
        placeCount, runCount, exportCount, complete,
        noteCount = memoryCount, threadCount = threadCount, otherCount = otherCount,
        repositories = if (names == null) emptyList() else sdkValues(names.len(), names::get) { it },
        copies = if (sent == null) emptyList() else {
            sdkValues(sent.len(), sent::get) { copy ->
                PriorCopy(listOf(copy.provider, copy.model).filter(String::isNotBlank), copy.atMs, copy.rotate || copy.possible, copy.label)
            }
        },
        noteId = noteId,
        neverLeft = neverLeft,
    )
}

/** T39: how much of the history has the selected text, where it went, and what redacting it does not reach. */
@Composable
internal fun PrivacyPreviewDialog(ui: PrivacyUi, preview: PrivacyPreview, onDecide: (confirm: Boolean) -> Unit) {
    val body = listOfNotNull(
        stringResource(R.string.private_counts, preview.placeCount, preview.runCount, preview.exportCount),
        // a value in the memory or a thread alone would read as one that stands nowhere
        if (0 < preview.noteCount || 0 < preview.threadCount || 0 < preview.otherCount) {
            stringResource(R.string.private_counts_more, preview.noteCount, preview.threadCount, preview.otherCount)
        } else {
            null
        },
        // a count that is not whole is never said as one that is
        if (preview.complete) null else stringResource(R.string.private_incomplete),
    ) + preview.repositories.map { stringResource(R.string.private_repository, it) } + preview.copies.words() + listOfNotNull(
        if (preview.neverLeft) stringResource(R.string.private_never_left) else null,
        if (ui.deviceOnly) stringResource(R.string.private_local) else null,
        stringResource(R.string.private_copies),
        privacyNote(preview.noteId),
    )
    PrivateConfirm(
        title = stringResource(R.string.private_redact), body = body.joinToString("\n\n"),
        confirm = KitAction(stringResource(R.string.private_redact), enabled = !ui.busy) { onDecide(true) },
        onDismiss = { onDecide(false) },
    )
}

/** UTF-8 bytes of exactly the selected text. A split surrogate or an empty selection is none. */
internal fun selectedBytes(text: CharSequence, anchor: Int, focus: Int): ByteArray? {
    val start = minOf(anchor, focus)
    val end = maxOf(anchor, focus)
    if (start < 0 || text.length < end || end <= start) return null
    if (text[start].isLowSurrogate() || text[end - 1].isHighSurrogate()) return null
    val encoded = Charsets.UTF_8.encode(CharBuffer.wrap(text, start, end))
    return try {
        ByteArray(encoded.remaining()).also { encoded.get(it) }
    } finally {
        if (encoded.hasArray()) encoded.array().fill(0)
    }
}

// as many as a wide window has room for
private const val TAB_STOPS = 40

/**
 * A text of the run that can be selected. Where the run can be redacted it is
 * the platform's own view, the only one that gives the selected range to
 * Redact without the clipboard.
 */
@Composable
internal fun RunSelectableText(text: String, color: Color, style: TextStyle, modifier: Modifier = Modifier) {
    val action = LocalPrivacyAction.current
    val erase = LocalRunErase.current
    if (action == null && erase == null) {
        SelectionContainer(modifier) { KitTabText(AnnotatedString(text), writtenText.merge(style), color) }
        return
    }
    val onSelected by rememberUpdatedState(action)
    val onErase by rememberUpdatedState(erase)
    val eraseWords = stringResource(R.string.record_erase_menu)
    val face = LocalFontFamilyResolver.current.resolve(style.fontFamily, style.fontWeight ?: FontWeight.Normal).value as Typeface
    // its menus are made with the view, so one that gets another thing to offer is made anew
    key(action != null, erase != null) { AndroidView(
        modifier = modifier,
        factory = { context ->
            TextView(context).apply {
                setTextIsSelectable(true)
                if (erase != null) {
                    ViewCompat.addAccessibilityAction(this, eraseWords) { _, _ ->
                        onErase?.invoke()
                        true
                    }
                }
                textAlignment = View.TEXT_ALIGNMENT_TEXT_START
                customSelectionActionModeCallback = object : ActionMode.Callback {
                    private var redact: MenuItem? = null
                    private var eraseItem: MenuItem? = null

                    override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                        if (action != null) redact = menu.add(R.string.private_redact)
                        if (erase != null) eraseItem = menu.add(R.string.record_erase_menu)
                        return true
                    }

                    override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false

                    override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                        if (item === eraseItem) {
                            mode.finish()
                            onErase?.invoke()
                            return true
                        }
                        if (item !== redact) return false
                        val bytes = selectedBytes(this@apply.text, selectionStart, selectionEnd)
                        mode.finish()
                        if (bytes != null) onSelected?.invoke(bytes)
                        return true
                    }

                    override fun onDestroyActionMode(mode: ActionMode) {
                        redact = null
                        eraseItem = null
                    }
                }
            }
        },
        update = { view ->
            view.setTextColor(color.toArgb())
            view.textSize = style.fontSize.value
            view.typeface = face
            view.textDirection = if (style.textDirection == TextDirection.Ltr) View.TEXT_DIRECTION_LTR else View.TEXT_DIRECTION_FIRST_STRONG
            val stop = TAB_COLUMNS * view.paint.measureText("0")
            if (view.text.toString() != text || '\t' in text && view.tag != stop) {
                view.tag = stop
                // the platform's own stops are 20 pixels apart; past these ones they go on
                view.text = if ('\t' !in text) text else SpannableString(text).apply {
                    for (i in 1..TAB_STOPS) setSpan(TabStopSpan.Standard((i * stop).roundToInt()), 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
                }
            }
        },
    ) }
}
