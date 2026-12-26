package com.bringyour.network.ui.account.filelinks

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sidecar
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The file links' controller, for the Bridge's page and for a file's own. Nothing of it is kept over a background, where the sdk forgets a link that was made. */
@HiltViewModel
internal class FileLinksViewModel @Inject constructor(
    @ApplicationContext context: Context,
    access: SidecarSdkAccess,
    sidecarHost: SidecarHost,
) : ViewModel() {
    val host = sidecarHost.state
    val page = sidecarPage(sidecarHost, access, Sidecar::openFileLinksViewController, ::FileLinksController)
    val sheets = FileLinkSheetsState(viewModelScope, fileLinkDirectory(context), ::port)

    // one for each controller: gomobile holds any two of its values equal
    private var ported: SdkFileLinks? = null

    private fun port(): FileLinksPort? {
        val controller = page.controller ?: return null
        return ported?.takeIf { it.controller === controller } ?: SdkFileLinks(controller).also { ported = it }
    }

    override fun onCleared() = sheets.close()
}

/**
 * The two sheets: the one that makes a link and the one that gets a file. The
 * sdk makes the link and gets the file; here are the copies in this app's own
 * folder, which the sdk reads and writes. Main thread.
 */
@Stable
internal class FileLinkSheetsState(
    private val scope: CoroutineScope,
    private val folder: File,
    private val port: () -> FileLinksPort?,
    private val isFileLink: (String) -> Boolean = Sdk::sidecarIsFileLink,
) {
    /** The file on the sheet that makes a link, null while that is closed. */
    var sharing: FileToShare? by mutableStateOf(null)
        private set

    /** It is being copied, or the sdk hasn't said yet that it has it. */
    var preparing by mutableStateOf(false)
        private set

    /** Why it couldn't be copied, an Sdk.SidecarFileLinkError*, or "". */
    var copyErrorId by mutableStateOf("")
        private set

    /** The sheet that gets a file, null while that is closed. */
    var getting: FileGetting? by mutableStateOf(null)
        private set

    /** The sheet closed while its link was being made. It is made still, and its copy stays until then. */
    var leaving by mutableStateOf(false)
        private set

    private var copying: Job? = null
    private var copy: File? = null

    // the controller that was asked for the link, and what it held then
    private var maker: FileLinksPort? = null
    private var askedVersion = 0L
    private var makeStepId = ""

    /** Whether a page has to follow the controller. */
    val isActive: Boolean get() = sharing != null || getting != null || leaving

    fun share(file: FileToShare) {
        if (sharing == null) sharing = file
    }

    /** The person's yes, on the sheet that said for whom and how long. A failed one is asked for again with the copy that is there. */
    fun make(useCount: Long, expiresMillis: Long) {
        val file = sharing ?: return
        val to = port() ?: return
        if (preparing || leaving || makeStepId == Sdk.SidecarFileLinkStepRuns) return
        preparing = true
        copyErrorId = ""
        copying = scope.launch {
            val read = copy?.let { FileCopy(it) } ?: file.copy()
            copy = read.file
            if (read.file == null || port() !== to) {
                preparing = false
                copyErrorId = read.errorId.ifEmpty { Sdk.SidecarFileLinkErrorOffline }
                return@launch
            }
            maker = to
            askedVersion = to.version()
            to.makeLink(read.file.path, file.name, useCount, expiresMillis)
        }
    }

    /** The link that was made, "" for none: for Copy and Send alone. */
    fun madeLink(): String = maker?.takeIf { it === port() }?.madeLink().orEmpty()

    fun closeShare() {
        sharing = null
        copyErrorId = ""
        copying?.cancel()
        copying = null
        if (maker != null && (preparing || makeStepId == Sdk.SidecarFileLinkStepRuns)) leaving = true else leave()
        preparing = false
    }

    private fun leave() {
        maker?.closeMade()
        maker = null
        makeStepId = ""
        leaving = false
        dropCopy()
    }

    private fun dropCopy() {
        copy?.delete()
        copy = null
    }

    fun get() {
        if (getting == null) getting = FileGetting(fileLinkPlace(folder), isFileLink)
    }

    /** Gets the file. After a failure the same call goes on from there, which is still one use of the link. */
    fun getFile() {
        val now = getting ?: return
        val from = port() ?: return
        if (!now.canGet) return
        folder.mkdirs()
        now.ask(from)
    }

    fun closeGet() {
        getting?.close()
        getting = null
    }

    /** What the controller holds now, null while there is none. */
    fun saw(ui: FileLinksUi?) {
        val now = port()
        getting?.saw(ui, now)
        val asked = maker ?: return
        if (asked !== now) {
            // it ended over a background, and forgot the link
            maker = null
            sharing = null
            preparing = false
            leave()
            return
        }
        if (ui == null || ui.version <= askedVersion) return
        makeStepId = ui.makeStepId
        when (ui.makeStepId) {
            Sdk.SidecarFileLinkStepRuns -> preparing = false
            Sdk.SidecarFileLinkStepDone, Sdk.SidecarFileLinkStepFailed -> {
                preparing = false
                if (ui.makeStepId == Sdk.SidecarFileLinkStepDone) dropCopy()
                if (leaving) leave()
            }
            // the person can't be read any more, so the sdk forgot the link
            else -> if (!preparing) closeShare()
        }
    }

    fun close() {
        copying?.cancel()
        dropCopy()
        closeGet()
    }
}

/** What the sheet that gets a file holds. The link is a secret: it is in no state that is saved and in no log. */
@Stable
internal class FileGetting(val file: File, private val isFileLink: (String) -> Boolean) {
    var link = ""
        private set

    /** Whether what was pasted is a file link, and whether it is anything. */
    var isLink by mutableStateOf(false)
        private set
    var isBlank by mutableStateOf(true)
        private set

    /** What the person calls it: the link doesn't say. */
    var name by mutableStateOf(TextFieldValue())

    /** The file came, whole. */
    var got by mutableStateOf(false)
        private set
    var place by mutableStateOf(FilePlace.None)

    /** It was asked for, and the sdk hasn't said yet that it began. */
    var asked by mutableStateOf(false)
        private set

    private var from: FileLinksPort? = null
    private var askedVersion = 0L

    val canGet: Boolean get() = isLink && name.text.isNotBlank() && !asked && !got

    fun paste(text: String) {
        link = text
        isBlank = text.isBlank()
        isLink = !isBlank && isFileLink(text)
    }

    fun ask(port: FileLinksPort) {
        from = port
        askedVersion = port.version()
        asked = true
        port.openLink(link, file.path)
    }

    fun saw(ui: FileLinksUi?, now: FileLinksPort?) {
        val asker = from ?: return
        if (asker !== now) {
            // it ended over a background, with what had come so far
            from = null
            asked = false
            return
        }
        if (ui == null || ui.version <= askedVersion) return
        if (ui.openStepId.isNotEmpty()) asked = false
        if (ui.openStepId == Sdk.SidecarFileLinkStepDone) got = true
    }

    fun close() {
        link = ""
        from?.closeOpened()
        from = null
        file.delete()
    }

    override fun toString(): String = "FileGetting"
}

/** Where a file that came is on its way to the place the person chose. */
internal enum class FilePlace { None, Saving, Saved, Failed }
