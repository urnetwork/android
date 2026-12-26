package com.bringyour.network.ui.account.filelinks

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarFileLinksSnapshot
import com.bringyour.sdk.SidecarFileLinksViewController
import com.bringyour.sdk.SidecarFileLinksViewListener
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController

/** The links to files of this device, and the two sheets over them (sdk, sidecar_file_links_view_controller.go). No link is in it. */
@Immutable
internal data class FileLinksUi(
    val read: PageRead,
    val version: Long = 0,
    // how long a link works beyond its own end, an Sdk.SidecarFileLinkWhile*
    val whileId: String = "",
    val links: List<FileLinkUi> = emptyList(),
    val endErrorId: String = "",
    // an Sdk.SidecarFileLinkStep*, and an Sdk.SidecarFileLinkError* where it failed
    val makeStepId: String = "",
    val makeErrorId: String = "",
    val madeUseCount: Long = 0,
    val madeEndsAtMillis: Long = 0,
    val openStepId: String = "",
    val openErrorId: String = "",
    val openByteCount: Long = 0,
    // 0 until it is known
    val openTotalByteCount: Long = 0,
)

/** One link. Its [id] ends it, and opens nothing. */
@Immutable
internal data class FileLinkUi(
    val id: String,
    val name: String,
    // under 0 for any number
    val useLeftCount: Long,
    val endsAtMillis: Long,
    val serving: Boolean = true,
    val unread: Boolean = false,
    val ending: Boolean = false,
)

internal class FileLinksController(private val controller: SidecarFileLinksViewController) : KitController<SidecarFileLinksSnapshot, FileLinksUi> {
    override val viewController: ViewController get() = controller
    override fun listen(changed: () -> Unit): Sub? = controller.addListener(SidecarFileLinksViewListener { changed() })
    override fun snapshotSince(version: Long): SidecarFileLinksSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarFileLinksSnapshot): Long = snapshot.version
    override fun read(snapshot: SidecarFileLinksSnapshot, previous: FileLinksUi?): FileLinksUi = fileLinksUi(snapshot)
    override fun close() = controller.close()
}

private fun fileLinksUi(snapshot: SidecarFileLinksSnapshot) = FileLinksUi(
    read = snapshot.read.toPage(),
    version = snapshot.version,
    whileId = snapshot.whileId,
    links = snapshot.links.let { rows ->
        sdkValues(rows.len(), rows::get) { FileLinkUi(it.id, it.name, it.useLeftCount, it.endsAtMillis, it.serving, it.unread, it.ending) }
    },
    endErrorId = snapshot.endErrorId,
    makeStepId = snapshot.makeStepId,
    makeErrorId = snapshot.makeErrorId,
    madeUseCount = snapshot.madeUseCount,
    madeEndsAtMillis = snapshot.madeEndsAtMillis,
    openStepId = snapshot.openStepId,
    openErrorId = snapshot.openErrorId,
    openByteCount = snapshot.openByteCount,
    openTotalByteCount = snapshot.openTotalByteCount,
)

/** What the sheets do with the sdk's controller. */
internal interface FileLinksPort {
    /** The version of what the controller holds now. */
    fun version(): Long
    fun makeLink(path: String, name: String, useCount: Long, expiresMillis: Long)
    fun madeLink(): String
    fun closeMade()
    fun openLink(text: String, path: String)
    fun closeOpened()
}

internal class SdkFileLinks(val controller: SidecarFileLinksViewController) : FileLinksPort {
    override fun version(): Long = controller.snapshot?.version ?: 0
    override fun makeLink(path: String, name: String, useCount: Long, expiresMillis: Long) = controller.makeLink(path, name, useCount, expiresMillis)
    override fun madeLink(): String = controller.madeLink
    override fun closeMade() = controller.closeMade()
    override fun openLink(text: String, path: String) = controller.openLink(text, path)
    override fun closeOpened() = controller.closeOpened()
}

/** What the list of links does. */
internal interface FileLinksActions {
    fun refresh() = Unit

    /** Picks a file, which the sheet for its link then opens with. */
    fun pick() = Unit
    fun open() = Unit
    fun end(id: String) = Unit
}

internal fun fileLinkFailedTryAgain(errorId: String): Boolean = when (errorId) {
    Sdk.SidecarFileLinkErrorOffline, Sdk.SidecarFileLinkErrorCutOff, Sdk.SidecarFileLinkErrorNotServed,
    Sdk.SidecarFileLinkErrorFailed, Sdk.SidecarFileLinkErrorFileChanged -> true
    else -> false
}
