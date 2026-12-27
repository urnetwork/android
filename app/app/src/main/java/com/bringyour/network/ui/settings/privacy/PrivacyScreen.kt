package com.bringyour.network.ui.settings.privacy

import android.graphics.Typeface
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.widget.TextView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.tabletReadableColumn
import com.bringyour.sdk.SidecarPrivacyCaveatList
import com.bringyour.sdk.SidecarPrivacyRow
import java.nio.CharBuffer
import java.text.DateFormat
import java.util.Date

/** Show recorded times in the device's language and time zone. */
private fun timeLabel(ms: Long): String = DateFormat.getDateTimeInstance().format(Date(ms))

/** T40 and T41. A failed vault read leaves the redaction list available. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PrivacyScreen(model: PrivateScreens = hiltViewModel(), onBack: () -> Unit) {
    LifecycleResumeEffect(model) {
        model.show()
        onPauseOrDispose { model.hide() }
    }
    val reading by model.reading.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.private_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = { model.show() }) {
                        Icon(Icons.Filled.Refresh, stringResource(R.string.dev_refresh))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).tabletReadableColumn().fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val displayed = reading
            val data = displayed?.privacy
            if (displayed == null || data == null) {
                Text(stringResource(R.string.sidecar_state_unavailable))
            } else if (data.busy) {
                CircularProgressIndicator()
            } else {
                if (displayed.canRegister) PresenceRegistration(displayed) { model.register(displayed) }
                PrivacyNotices(
                    data.deviceOnly, data.rewritePending, data.rescanPending, data.teamDeliveryPending,
                    unreached = data.unreached.isNotEmpty(),
                )
                PriorCopies(data.caveats)
                Text(stringResource(R.string.private_redacted), style = MaterialTheme.typography.titleLarge)
                if (data.listUnavailable) {
                    Text(stringResource(R.string.sidecar_state_unavailable))
                } else {
                    for (i in 0L until data.entries.len()) {
                        DecisionRow(model, displayed, i, data.entries.get(i))
                    }
                }
                Text(stringResource(R.string.private_saved), style = MaterialTheme.typography.titleLarge)
                if (data.savedUnavailable) {
                    Text(stringResource(R.string.sidecar_state_unavailable))
                } else {
                    for (i in 0L until data.saved.len()) {
                        val row = data.saved.get(i)
                        SavedRow(
                            displayed, i, row.label, row.destination, row.firstSeenMs, row.lastUsedMs, row.canErase,
                        ) { model.erase(displayed, i) }
                    }
                }
            }
        }
    }
}

/**
 * The SDK distinguishes local work, older copies, and notices still awaiting delivery. After an answer that redacted
 * a value it names the places no program reaches.
 */
@Composable
internal fun PrivacyNotices(
    deviceOnly: Boolean,
    rewritePending: Boolean,
    rescanPending: Boolean,
    teamDeliveryPending: Boolean,
    unreached: Boolean = false,
) {
    if (deviceOnly) Text(stringResource(R.string.private_local))
    if (rewritePending) Text(stringResource(R.string.private_copies))
    if (rescanPending) Text(stringResource(R.string.private_rescan))
    if (teamDeliveryPending) Text(stringResource(R.string.private_team_pending))
    if (unreached) Text(stringResource(R.string.private_unreached))
}

/** A separate, unsaved confirmation before requesting any platform credential. */
@Composable
internal fun PresenceRegistration(displayed: PrivateReading, register: () -> Unit) {
    var confirm by remember(displayed) { mutableStateOf(false) }
    TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.private_add_key)) }
    if (confirm) FoldSafeAlertDialog(
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = { confirm = false },
        text = { Text(stringResource(R.string.private_add_key_confirm)) },
        confirmButton = {
            Button(onClick = {
                confirm = false
                register()
            }) { Text(stringResource(R.string.add)) }
        },
        dismissButton = {
            TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** Each previous recipient, recorded at the time of sending: of one value, or of the value just redacted. */
@Composable
private fun PriorCopies(list: SidecarPrivacyCaveatList?) {
    if (list == null) return
    for (i in 0L until list.len()) {
        val item = list.get(i)
        Text(listOf(item.provider, item.model, item.label, timeLabel(item.atMs)).filter(String::isNotBlank).joinToString(" · "))
        if (item.rotate || item.possible) Text(stringResource(R.string.private_sent))
    }
}

/** The SDK decides actions, recommendation, and question grouping. */
@Composable
private fun DecisionRow(model: PrivateScreens, displayed: PrivateReading, index: Long, row: SidecarPrivacyRow) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(listOf(row.kind, row.tail).filter(String::isNotBlank).joinToString(" · "))
            if (row.maskedContext.isNotEmpty()) Text(row.maskedContext)
            Text(listOf(row.place, row.run, timeLabel(row.firstSeenMs)).filter(String::isNotBlank).joinToString(" · "))
            if (row.kept) Text(stringResource(R.string.private_kept))
            if (!row.kept && !row.canKeep && !row.canRedact) Text(stringResource(R.string.private_redacted))
            if (row.decidedBy.isNotEmpty()) Text(row.decidedBy)
            PriorCopies(row.caveats)
            DecisionActions(row.recommended, row.canRedact, row.canKeep, row.canRedactAll) { keep, all ->
                model.decide(displayed, index, keep, all)
            }
        }
    }
}

/** Only the controls offered for this snapshot are actionable. */
@Composable
internal fun DecisionActions(
    recommended: Boolean,
    canRedact: Boolean,
    canKeep: Boolean,
    canRedactAll: Boolean,
    decide: (keep: Boolean, all: Boolean) -> Unit,
) {
    if (recommended) Text(stringResource(R.string.private_recommended))
    if (canRedact) Button(onClick = { decide(false, false) }) { Text(stringResource(R.string.private_redact)) }
    if (canKeep) TextButton(onClick = { decide(true, false) }) { Text(stringResource(R.string.private_keep)) }
    if (canRedactAll) TextButton(onClick = { decide(false, true) }) { Text(stringResource(R.string.private_redact_all)) }
}

/** Confirmation is attached to the displayed instance and vanishes on refresh. */
@Composable
internal fun SavedRow(
    displayed: PrivateReading,
    index: Long,
    label: String,
    destination: String,
    firstSeenMs: Long,
    lastUsedMs: Long,
    canErase: Boolean,
    erase: () -> Unit,
) {
    var confirm by remember(displayed, index) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            Text(destination)
            Text(stringResource(R.string.private_saved_at, timeLabel(firstSeenMs)))
            if (lastUsedMs > 0) Text(stringResource(R.string.private_used_at, timeLabel(lastUsedMs)))
            if (canErase) TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.private_erase)) }
        }
    }
    if (confirm && canErase) FoldSafeAlertDialog(
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.private_erase_check)) },
        text = { Text(label + "\n" + destination) },
        confirmButton = {
            Button(onClick = {
                confirm = false
                erase()
            }) { Text(stringResource(R.string.private_erase)) }
        },
        dismissButton = {
            TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** The menu acts on this run's visible text, never a clipboard entry. */
private val LocalPrivacyAction = staticCompositionLocalOf<((ByteArray) -> Unit)?> { null }

/** Install the action for this run without exposing it to other composables. */
@Composable
internal fun RunSelection(select: ((ByteArray) -> Unit)?, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPrivacyAction provides select, content = content)
}

/** Review all decisions without passing the run, a question or any value into navigation. */
@Composable
internal fun RunPrivacyScope(deviceOnly: Boolean, openPrivacy: (() -> Unit)?) {
    if (deviceOnly) Text(stringResource(R.string.private_local))
    if (openPrivacy != null) {
        TextButton(onClick = openPrivacy) { Text(stringResource(R.string.private_title)) }
    }
}

/** Present the current run's question card without interrupting the run. */
@Composable
internal fun RunPrivacy(
    run: String?,
    revision: Long?,
    openPrivacy: (() -> Unit)?,
    model: PrivateScreens = hiltViewModel(),
    content: @Composable () -> Unit,
) {
    if (run == null) {
        content()
        return
    }
    LifecycleResumeEffect(model, run) {
        model.show(run = run)
        onPauseOrDispose { model.hide() }
    }
    val reading by model.reading.collectAsStateWithLifecycle()
    val displayed = reading
    val data = displayed?.privacy
    LaunchedEffect(revision) {
        if (displayed != null && data != null && data.run == run && data.preview == null) model.refresh(displayed)
    }
    if (displayed == null || data == null || data.run != run) {
        content()
        return
    }
    val select: (ByteArray) -> Unit = { model.preview(displayed, it) }
    RunSelection(select) {
        Column(Modifier.fillMaxSize()) {
            if (data.questions > 0) {
                var show by remember(run) { mutableStateOf(false) }
                TextButton(onClick = { show = !show }) {
                    Text(stringResource(R.string.private_questions, data.questions))
                }
                if (show) Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    RunPrivacyScope(data.deviceOnly, openPrivacy)
                    for (i in 0L until data.entries.len()) {
                        DecisionRow(model, displayed, i, data.entries.get(i))
                    }
                }
            }
            if (data.rewritePending) Text(stringResource(R.string.private_copies))
            if (data.unreached.isNotEmpty()) Text(stringResource(R.string.private_unreached))
            PriorCopies(data.caveats)
            Column(Modifier.weight(1f)) { content() }
        }
    }
    val preview = data.preview ?: return
    FoldSafeAlertDialog(
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = { model.confirm(displayed, false) },
        title = { Text(stringResource(R.string.private_redact)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PreviewCounts(
                    preview.placeCount, preview.runCount, preview.exportCount, preview.complete,
                    notes = preview.memoryCount, threads = preview.threadCount, others = preview.otherCount,
                )
                if (preview.sample) {
                    for (i in 0L until preview.places.len()) {
                        val place = preview.places.get(i)
                        Text(place.kind + " · " + timeLabel(place.firstSeenMs))
                    }
                }
                for (i in 0L until preview.fileRepositories.len()) {
                    Text(stringResource(R.string.private_repository, preview.fileRepositories.get(i)))
                }
                PriorCopies(preview.caveats)
                Text(stringResource(R.string.private_local))
                Text(stringResource(R.string.private_copies))
            }
        },
        confirmButton = {
            Button(onClick = { model.confirm(displayed, true) }) { Text(stringResource(R.string.private_redact)) }
        },
        dismissButton = {
            TextButton(onClick = { model.confirm(displayed, false) }) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** A partial preview must not imply that its counts are exhaustive. */
@Composable
internal fun PreviewCounts(
    places: Long,
    runs: Long,
    exports: Long,
    complete: Boolean,
    notes: Long = 0,
    threads: Long = 0,
    others: Long = 0,
) {
    Text(stringResource(R.string.private_counts, places, runs, exports))
    // a value in the memory or a thread alone would read as one that stands nowhere
    if (notes > 0 || threads > 0 || others > 0) Text(stringResource(R.string.private_counts_more, notes, threads, others))
    if (!complete) Text(stringResource(R.string.private_incomplete))
}

/** UTF-8 bytes of exactly the selected text. A split surrogate or empty
 * selection cannot enter the review.
 */
internal fun selectedBytes(text: CharSequence, anchor: Int, focus: Int): ByteArray? {
    val start = minOf(anchor, focus)
    val end = maxOf(anchor, focus)
    if (start < 0 || end > text.length || start >= end) return null
    if (text[start].isLowSurrogate() || text[end - 1].isHighSurrogate()) return null
    val encoded = Charsets.UTF_8.encode(CharBuffer.wrap(text, start, end))
    return try {
        ByteArray(encoded.remaining()).also { encoded.get(it) }
    } finally {
        if (encoded.hasArray()) encoded.array().fill(0)
    }
}

/**
 * Preserve the row's typography when selection becomes available.
 * Redact hands only the selected range directly to the SDK without copying.
 */
@Composable
internal fun RunSelectableText(text: String, color: Color, style: TextStyle? = null) {
    val action = LocalPrivacyAction.current
    val rowStyle = style ?: MaterialTheme.typography.bodyMedium
    if (action == null) {
        Text(text, style = rowStyle, color = color)
        return
    }
    val onSelected by rememberUpdatedState(action)
    // Ordinary answers keep the platform face. Resolve explicit prompt and tool styles as Compose does.
    val face = if (style == null) Typeface.DEFAULT else LocalFontFamilyResolver.current.resolve(
        style.fontFamily, style.fontWeight ?: FontWeight.Normal,
    ).value as Typeface
    AndroidView(
        factory = { context ->
            TextView(context).apply {
                setTextIsSelectable(true)
                customSelectionActionModeCallback = object : ActionMode.Callback {
                    private var redact: MenuItem? = null

                    override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                        redact = menu.add(R.string.private_redact)
                        return true
                    }

                    override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false

                    override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                        if (item !== redact) return false
                        val bytes = selectedBytes(this@apply.text, selectionStart, selectionEnd)
                        mode.finish()
                        if (bytes != null) onSelected(bytes)
                        return true
                    }

                    override fun onDestroyActionMode(mode: ActionMode) { redact = null }
                }
            }
        },
        update = { view ->
            if (view.text.toString() != text) view.text = text
            view.setTextColor(color.toArgb())
            view.textSize = rowStyle.fontSize.value
            view.typeface = face
        },
    )
}
