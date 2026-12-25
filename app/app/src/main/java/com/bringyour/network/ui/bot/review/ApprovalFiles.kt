package com.bringyour.network.ui.bot.review

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.ui.components.FoldSafeModalBottomSheet
import com.bringyour.network.ui.support.supportImageSample
import com.bringyour.network.ui.theme.SheetBackground
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextOnBackground
import com.bringyour.sdk.SidecarApprovalItem
import com.bringyour.sdk.SidecarApprovals
import java.util.concurrent.ExecutorService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One file of a message to support that waits for the person's decision (DESIGN-COMPUTE 28.8). */
internal data class ApprovalFile(
    val index: Long,
    // escaped by the core as untrusted text
    val name: String,
    val byteCount: Long,
    // the hash the request signed
    val sha256: String,
    // the card's text holds it whole
    val inText: Boolean,
)

/** One file whole: a text's lines, or an image's bytes. */
internal class ApprovalFileContent(val text: String, val image: ByteArray?)

/** The files the person saw whole on this Sidecar, by request and hash, for as long as it stays open. */
internal class ApprovalFilesShown {
    private val shown = mutableStateMapOf<Pair<String, String>, Unit>()

    fun holds(approvalId: String, sha256: String): Boolean = (approvalId to sha256) in shown

    fun add(approvalId: String, sha256: String) {
        shown[approvalId to sha256] = Unit
    }
}

/**
 * The files of one waiting message. This device approves it only once the
 * person saw each whole, in the card's text or opened here. The sdk counts a
 * file as shown when it is read, so it is read only as it is opened, and a
 * picture that does not draw leaves the message unapproved here.
 */
internal class ApprovalFiles(
    private val approvalId: String,
    val files: List<ApprovalFile>,
    // another device holds them, or one changed: the card's text says why, and the request offers deny alone
    val withheld: Boolean,
    private val shown: ApprovalFilesShown,
    // answers once, on any thread, null where the file could not be read
    val read: (ApprovalFile, (ApprovalFileContent?) -> Unit) -> Unit,
) {
    val allShown: Boolean get() = !withheld && files.all(::isShown)

    fun isShown(file: ApprovalFile): Boolean = file.inText || shown.holds(approvalId, file.sha256)

    fun showed(file: ApprovalFile) = shown.add(approvalId, file.sha256)

    companion object {
        /** The files [item] names, read through [approvals] on [worker]; null for a request that names none. */
        fun of(
            item: SidecarApprovalItem,
            approvals: SidecarApprovals,
            worker: ExecutorService,
            shown: ApprovalFilesShown,
            verified: () -> Boolean,
        ): ApprovalFiles? {
            val named = item.files ?: return null
            val id = item.approvalId ?: return null
            val list = named.files
            val files = if (list == null) listOf() else (0L until list.len()).mapNotNull { list.get(it) }.map {
                ApprovalFile(it.index, it.name.orEmpty(), it.byteCount, it.sha256.orEmpty(), it.inText)
            }
            return ApprovalFiles(id.idStr, files, !named.withheld.isNullOrEmpty(), shown) { file, answer ->
                worker.executeOrDrop {
                    val content = runCatching {
                        require(verified())
                        val whole = checkNotNull(approvals.readFile(id, file.index))
                        ApprovalFileContent(whole.text.orEmpty(), whole.image?.takeIf { it.isNotEmpty() })
                    }.getOrNull()
                    runCatching { answer(content) }
                }
            }
        }
    }
}

// how far a file's opening is
private sealed interface ApprovalFileView {
    data object Reading : ApprovalFileView

    data object Failed : ApprovalFileView

    data class Text(val text: String) : ApprovalFileView

    data class Picture(val bitmap: Bitmap) : ApprovalFileView
}

/** Each file of a waiting message, which opens whole over the card; approving waits until all were seen. */
@Composable
internal fun ApprovalFilesRows(files: ApprovalFiles, modifier: Modifier = Modifier) {
    // not keyed by files: a new read of the approvals must not close what the person is reading
    var open by remember { mutableStateOf<ApprovalFile?>(null) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (file in files.files) {
            val size = Formatter.formatShortFileSize(LocalContext.current, file.byteCount)
            Text(
                "${file.name} · $size",
                style = MaterialTheme.typography.bodySmall,
                color = TextOnBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            when {
                files.withheld || file.inText -> Unit
                else -> OutlinedButton(onClick = { open = file }) {
                    Text(stringResource(if (files.isShown(file)) R.string.approval_file_again else R.string.approval_file_open))
                }
            }
        }
        if (!files.withheld && !files.allShown) {
            Text(stringResource(R.string.approval_files_first), style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
    }
    open?.let { file -> ApprovalFileSheet(files, file) { open = null } }
}

@Composable
private fun ApprovalFileSheet(files: ApprovalFiles, file: ApprovalFile, close: () -> Unit) {
    var view by remember(file) { mutableStateOf<ApprovalFileView>(ApprovalFileView.Reading) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(file) {
        files.read(file) { content ->
            scope.launch {
                view = when {
                    content == null -> ApprovalFileView.Failed
                    content.image == null -> ApprovalFileView.Text(content.text)
                    else -> withContext(Dispatchers.Default) { approvalPicture(content.image) }
                        ?.let(ApprovalFileView::Picture) ?: ApprovalFileView.Failed
                }
                if (view !is ApprovalFileView.Failed) files.showed(file)
            }
        }
    }
    FoldSafeModalBottomSheet(onDismissRequest = close, containerColor = SheetBackground) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(file.name, style = MaterialTheme.typography.titleMedium, color = TextOnBackground, modifier = Modifier.semantics { heading() })
            when (val shown = view) {
                ApprovalFileView.Reading -> CircularProgressIndicator(Modifier.size(24.dp).align(Alignment.CenterHorizontally), color = TextMuted)
                ApprovalFileView.Failed -> Text(
                    stringResource(R.string.approval_file_failed),
                    color = TextOnBackground,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                is ApprovalFileView.Text -> Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    SelectionContainer {
                        Text(shown.text, style = MaterialTheme.typography.bodySmall, color = TextOnBackground, fontFamily = FontFamily.Monospace)
                    }
                }
                is ApprovalFileView.Picture -> ApprovalPicture(shown.bitmap, file.name, Modifier.weight(1f, fill = false))
            }
            TextButton(onClick = close, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.close)) }
        }
    }
}

/** The picture across the sheet; a tap shows it at its own size, for words too small to read otherwise. */
@Composable
private fun ApprovalPicture(bitmap: Bitmap, name: String, modifier: Modifier) {
    var whole by remember(bitmap) { mutableStateOf(true) }
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val tap = Modifier.clickable(role = Role.Image) { whole = !whole }
    if (whole) {
        Image(image, name, tap.then(modifier).fillMaxWidth().heightIn(min = 48.dp), contentScale = ContentScale.Fit)
    } else {
        Column(modifier.verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
            Image(image, name, tap, contentScale = ContentScale.None)
        }
    }
}

// decoded at most this many pixels on its longest side, which a device draws
private const val PICTURE_MAX_EDGE = 4096

private fun approvalPicture(bytes: ByteArray): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val options = BitmapFactory.Options().apply {
        inSampleSize = supportImageSample(bounds.outWidth, bounds.outHeight, PICTURE_MAX_EDGE)
    }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}.getOrNull()
