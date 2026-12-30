package com.bringyour.network.ui.bot.review

import android.graphics.Bitmap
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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.withResumed
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.bot.files.document.decodePicture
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
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarApprovalFiles
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One file of a message to support that waits for the person's decision (DESIGN-COMPUTE 28.8). */
@Immutable
internal data class ApprovalFile(
    val index: Long,
    // escaped by the core as untrusted text
    val name: String,
    val byteCount: Long,
    // the card's text holds it whole
    val inText: Boolean,
    // the person saw it whole, as the sdk counts it: an approval waits for each
    val shown: Boolean = inText,
)

/** The files of one waiting message. */
@Immutable
internal data class ApprovalFiles(
    val files: List<ApprovalFile>,
    // another device holds them, or one changed: the card's text says why, and the request offers deny alone
    val withheld: Boolean = false,
)

/** The files that a request names; null for one that names none. */
internal fun approvalFiles(named: SidecarApprovalFiles?): ApprovalFiles? = named?.let {
    ApprovalFiles(
        sdkValues(it.files.len(), it.files::get) { file ->
            ApprovalFile(file.index, file.name.orEmpty(), file.byteCount, file.inText, file.shown)
        },
        withheld = !it.withheld.isNullOrEmpty(),
    )
}

/** One file whole: a text's lines, or an image's bytes. */
internal class ApprovalFileContent(val text: String, val image: ByteArray?)

internal interface ApprovalFileReads {
    /** One file whole; null where it can't be read. */
    suspend fun read(approvalId: String, index: Long): ApprovalFileContent?

    /** The file was drawn whole and is in front of the person. An approval waits for this, so it is said of nothing else. */
    fun sayShown(approvalId: String, index: Long)
}

/** Reads the files of the waiting messages to support from the open Sidecar, for the pages that decide them. */
@HiltViewModel
internal class ApprovalFilesViewModel @Inject constructor(private val access: SidecarSdkAccess) : ViewModel(), ApprovalFileReads {
    override suspend fun read(approvalId: String, index: Long): ApprovalFileContent? = withContext(Dispatchers.IO) {
        runCatching {
            val whole = checkNotNull(access.sidecar.value).approvals.readFile(Sdk.parseId(approvalId), index)
            ApprovalFileContent(whole.text.orEmpty(), whole.image?.takeIf { it.isNotEmpty() })
        }.getOrNull()
    }

    // where it can't be said, the request stays unapproved and the file opens again
    override fun sayShown(approvalId: String, index: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { access.sidecar.value?.approvals?.sayFileShown(Sdk.parseId(approvalId), index) }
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

/** Each file of the message [approvalId] that waits, which opens whole over the card; approving waits until all were seen. */
@Composable
internal fun ApprovalFilesRows(
    approvalId: String,
    files: ApprovalFiles,
    modifier: Modifier = Modifier,
    reads: @Composable () -> ApprovalFileReads = { hiltViewModel<ApprovalFilesViewModel>() },
) {
    // not keyed by files: a new read of the approvals must not close what the person is reading
    var open by remember(approvalId) { mutableStateOf<ApprovalFile?>(null) }
    // the sdk tells again only of the last one, so its button's word goes by these too
    val seen = remember(approvalId) { mutableStateListOf<Long>() }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        for (file in files.files) {
            val size = Formatter.formatShortFileSize(LocalContext.current, file.byteCount)
            KitText(kitFacts(pageName(file.name), size).orEmpty(), KitType.detail, TextPrimary)
            if (!files.withheld && !file.inText) {
                val again = file.shown || file.index in seen
                KitButton(
                    KitAction(stringResource(if (again) R.string.approval_file_again else R.string.approval_file_open)) { open = file },
                    if (again) KitWeight.Text else KitWeight.Secondary,
                )
            }
        }
        if (!files.withheld && files.files.any { !it.shown }) KitNote(stringResource(R.string.approval_files_first))
    }
    open?.let { file ->
        val from = reads()
        ApprovalFileSheet(
            file,
            read = { from.read(approvalId, file.index) },
            onShown = {
                seen += file.index
                from.sayShown(approvalId, file.index)
            },
        ) { open = null }
    }
}

@Composable
private fun ApprovalFileSheet(file: ApprovalFile, read: suspend () -> ApprovalFileContent?, onShown: () -> Unit, close: () -> Unit) {
    var view by remember(file) { mutableStateOf<ApprovalFileView>(ApprovalFileView.Reading) }
    LaunchedEffect(file) {
        val content = read()
        view = when {
            content == null -> ApprovalFileView.Failed
            // one that is cut off or only begins like a picture doesn't draw
            content.image != null -> withContext(Dispatchers.Default) { decodePicture(content.image) }
                ?.let(ApprovalFileView::Picture) ?: ApprovalFileView.Failed
            // nothing came of a file that holds something
            content.text.isEmpty() && 0 < file.byteCount -> ApprovalFileView.Failed
            else -> ApprovalFileView.Text(content.text)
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
            is ApprovalFileView.Text -> {
                SelectionContainer { KitCodeText(shown.text, style = KitType.code) }
                OnceDrawn(onShown)
            }
            is ApprovalFileView.Picture -> {
                ApprovalPicture(shown.bitmap, file.name)
                OnceDrawn(onShown)
            }
        }
    }
}

/** Calls [seen] once what it stands beside was drawn, with the app in front of the person. */
@Composable
private fun OnceDrawn(seen: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        // it is laid out and drawn within the frame that ends before the second of these
        repeat(2) { withFrameNanos {} }
        lifecycle.withResumed(seen)
    }
}

/** The picture across the sheet; a tap shows it at its own size, for words too small to read otherwise. */
@Composable
private fun ApprovalPicture(bitmap: Bitmap, name: String) {
    var whole by remember(bitmap) { mutableStateOf(true) }
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val tap = Modifier.clickable(role = Role.Image) { whole = !whole }
    if (whole) {
        Image(image, name, tap.fillMaxWidth().heightIn(min = KitSpace.target), contentScale = ContentScale.Fit)
    } else {
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            Image(image, name, tap, contentScale = ContentScale.None)
        }
    }
}
