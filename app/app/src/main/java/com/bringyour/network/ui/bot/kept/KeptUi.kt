package com.bringyour.network.ui.bot.kept

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.settings.approvals.ApprovalPage
import com.bringyour.network.ui.settings.approvals.approvalPage
import com.bringyour.sdk.SidecarKeptFolder
import com.bringyour.sdk.SidecarKeptRepository
import com.bringyour.sdk.SidecarKeptSnapshot
import com.bringyour.sdk.SidecarKeptViewController
import com.bringyour.sdk.Sub

/** What Left open's Unsaved work draws: the sdk's SidecarKeptSnapshot. */
@Immutable
internal data class KeptUi(
    val read: PageRead,
    // 0 also where they couldn't be read
    val count: Long = 0,
    val folders: List<KeptFolder> = emptyList(),
    val diskLow: Boolean = false,
    // a SidecarKeptAct* value and the folder it is about, "" while nothing is on its way
    val actId: String = "",
    val actKey: String = "",
    val push: KeptPush? = null,
    val notice: KeptNotice = KeptNotice(),
)

/** One session's folder. Its path, its name and its repositories' names are not the app's words. */
@Immutable
internal data class KeptFolder(
    val key: String,
    val path: String = "",
    val name: String = "",
    val keptAtMillis: Long = 0,
    val former: Boolean = false,
    val unread: Boolean = false,
    val busy: Boolean = false,
    val repositories: List<KeptRepository> = emptyList(),
)

@Immutable
internal data class KeptRepository(
    val directory: String,
    val name: String = "",
    val commitCount: Int = 0,
    val fileCount: Int = 0,
    // a SidecarKept* value
    val wayId: String = "",
)

/** What a push would do: drawn as an agent's push is, and sent by its [digest] alone. */
@Immutable
internal data class KeptPush(val digest: String, val page: ApprovalPage)

@Immutable
internal data class KeptNotice(val id: String = "", val name: String = "", val folderGone: Boolean = false, val refusalId: String = "")

/** The sdk's controller of the kept folders (SidecarKeptViewController), which decides everything of the page. */
internal class SdkKeptController(override val viewController: SidecarKeptViewController) : KitController<SidecarKeptSnapshot, KeptUi> {

    override fun listen(changed: () -> Unit): Sub? = viewController.addListener { changed() }

    override fun snapshotSince(version: Long): SidecarKeptSnapshot? = viewController.getSnapshotSince(version)

    override fun version(snapshot: SidecarKeptSnapshot): Long = snapshot.version

    // its list is short, so each snapshot has it whole
    override fun read(snapshot: SidecarKeptSnapshot, previous: KeptUi?): KeptUi {
        val folders = snapshot.folders
        val push = snapshot.push
        return KeptUi(
            read = snapshot.read.toPage(),
            count = snapshot.count,
            folders = sdkValues(folders.len(), folders::get, ::folder),
            diskLow = snapshot.diskLow,
            actId = snapshot.actId,
            actKey = snapshot.actKey,
            // the same push is the same value, so its sheet stays as the person has it
            push = push?.detail?.let { detail -> previous?.push?.takeIf { it.digest == push.digest } ?: KeptPush(push.digest, approvalPage(detail)) },
            notice = KeptNotice(snapshot.noticeId, snapshot.noticeName, snapshot.noticeFolderGone, snapshot.refusalId),
        )
    }

    private fun folder(folder: SidecarKeptFolder): KeptFolder {
        val repositories = folder.repositories
        return KeptFolder(
            key = folder.key,
            path = folder.path,
            name = folder.name,
            keptAtMillis = folder.keptAtMillis,
            former = folder.former,
            unread = folder.unread,
            busy = folder.busy,
            repositories = sdkValues(repositories.len(), repositories::get, ::repository),
        )
    }

    private fun repository(repository: SidecarKeptRepository) =
        KeptRepository(repository.directory, repository.name, repository.commitCount.toInt(), repository.fileCount.toInt(), repository.wayId)

    override fun close() = viewController.close()
}
