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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitCodeText
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSpinner
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.support.supportImageSample
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarApprovalItem
import com.bringyour.sdk.SidecarApprovals
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject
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

/** What a page that decides a request knows of its files. While they were not read, or can't be, it isn't approved here. */
@Stable
internal class ApprovalFilesAsked(val files: ApprovalFiles?, private val read: Boolean, val failed: Boolean = false) {
    /** Nothing that the person hasn't seen goes out with a yes. */
    val allShown: Boolean get() = read && files?.allShown != false

    companion object {
        /** A request that names no files. */
        val None = ApprovalFilesAsked(files = null, read = true)
    }
}

/** Reads the files of the waiting messages to support from the open Sidecar, for the pages that decide them. */
@HiltViewModel
internal class ApprovalFilesViewModel @Inject constructor(private val access: SidecarSdkAccess) : ViewModel() {
    // a large file holds up no other page
    private val worker = Executors.newSingleThreadExecutor()
    private var opened: Sidecar? = null
    private var shown = ApprovalFilesShown()

    /** Main thread; the sdk is asked off it. */
    suspend fun read(approvalId: String): ApprovalFilesAsked {
        val sidecar = access.sidecar.value ?: return ApprovalFilesAsked(files = null, read = false)
        if (opened !== sidecar) {
            opened = sidecar
            shown = ApprovalFilesShown()
        }
        val seen = shown
        return withContext(Dispatchers.IO) {
            runCatching {
                val approvals = sidecar.approvals
                val pending = approvals.pending
                val item = (0L until pending.len()).firstNotNullOf { index -> pending.get(index)?.takeIf { it.approvalId?.idStr == approvalId } }
                ApprovalFilesAsked(ApprovalFiles.of(item, approvals, worker, seen) { access.sidecar.value === sidecar }, read = true)
            }.getOrElse { ApprovalFilesAsked(files = null, read = false, failed = true) }
        }
    }

    override fun onCleared() {
        worker.shutdown()
    }
}

/**
 * The files of the request [approvalId], as [version] of it names them. Only a message to support names any
 * (DESIGN-COMPUTE 28.8), and one is approved here only once they were read and each was seen whole.
 */
@Composable
internal fun approvalFilesOf(approvalId: String, actionId: String, version: Long): ApprovalFilesAsked {
    if (actionId != SUPPORT_SEND) return ApprovalFilesAsked.None
    val viewModel: ApprovalFilesViewModel = hiltViewModel()
    var asked by remember(approvalId, viewModel) { mutableStateOf<Pair<Long, ApprovalFilesAsked>?>(null) }
    LaunchedEffect(approvalId, version, viewModel) { asked = version to viewModel.read(approvalId) }
    val (of, last) = asked ?: return ApprovalFilesAsked(files = null, read = false)
    // what the person is reading stays open as the request changes, and approves nothing until its files were read again
    return if (of == version) last else ApprovalFilesAsked(last.files, read = false)
}

/** Under the request: its files, or that they can't be shown here. */
@Composable
internal fun ApprovalFilesParts(asked: ApprovalFilesAsked) {
    asked.files?.let { ApprovalFilesRows(it) }
    if (asked.failed) KitNote(stringResource(R.string.approval_note_support_files), tone = KitTone.Caution)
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
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        for (file in files.files) {
            val size = Formatter.formatShortFileSize(LocalContext.current, file.byteCount)
            KitText(kitFacts(pageName(file.name), size).orEmpty(), KitType.detail, TextPrimary)
            if (!files.withheld && !file.inText) {
                val again = files.isShown(file)
                KitButton(
                    KitAction(stringResource(if (again) R.string.approval_file_again else R.string.approval_file_open)) { open = file },
                    if (again) KitWeight.Text else KitWeight.Secondary,
                )
            }
        }
        if (!files.withheld && !files.allShown) KitNote(stringResource(R.string.approval_files_first))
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
    KitSheet(
        title = pageName(file.name),
        onDismiss = close,
        foot = { KitButton(KitAction(stringResource(R.string.close), onClick = close), KitWeight.Secondary, fill = true) },
    ) {
        when (val shown = view) {
            ApprovalFileView.Reading -> KitSpinner(stringResource(R.string.loading))
            ApprovalFileView.Failed -> KitNote(
                stringResource(R.string.approval_file_failed),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                KitTone.Caution,
            )
            is ApprovalFileView.Text -> SelectionContainer { KitCodeText(shown.text, style = KitType.code) }
            is ApprovalFileView.Picture -> ApprovalPicture(shown.bitmap, file.name)
        }
    }
}

/** The picture across the sheet; a tap shows it at its own size, for words too small to read otherwise. */
@Composable
private fun ApprovalPicture(bitmap: Bitmap, name: String) {
    var whole by remember(bitmap) { mutableStateOf(true) }
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val tap = Modifier.clickable(role = Role.Image) { whole = !whole }
    if (whole) {
        Image(image, name, tap.fillMaxWidth().heightIn(min = 48.dp), contentScale = ContentScale.Fit)
    } else {
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            Image(image, name, tap, contentScale = ContentScale.None)
        }
    }
}

// the core's act of an agent's message to support
private const val SUPPORT_SEND = "support_send"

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
