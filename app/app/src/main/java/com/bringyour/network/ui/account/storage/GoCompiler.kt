package com.bringyour.network.ui.account.storage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarGoCompilerSnapshot
import com.bringyour.sdk.SidecarGoCompilerViewController

/** The Go compiler that this app downloaded for its first build (sdk, sidecar_go_apps_compiler_view_controller.go). An app that brought its own keeps nothing here. */
@Immutable
internal data class GoCompilerUi(
    val read: PageRead,
    val byteCount: Long = 0,
    val canRemove: Boolean = false,
    val removing: Boolean = false,
    // why the last try to delete it changed nothing: an Sdk.SidecarGoAppError* value or Sdk.SidecarStaleOffline, with the core's own words
    val errorId: String = "",
    val errorText: String = "",
) {
    val shows: Boolean get() = read.shown.body == KitBody.Content
}

internal fun goCompilerController(controller: SidecarGoCompilerViewController) = object : KitController<SidecarGoCompilerSnapshot, GoCompilerUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarGoCompilerSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarGoCompilerSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarGoCompilerSnapshot, previous: GoCompilerUi?) = GoCompilerUi(
        read = snapshot.read.toPage(),
        byteCount = snapshot.keptByteCount,
        canRemove = snapshot.canRemove,
        removing = snapshot.removing,
        errorId = snapshot.errorId,
        errorText = snapshot.errorText,
    )
}

/** What it takes, and what deleting it costs: the next build asks for the download again, so this asks nothing. */
@Composable
internal fun GoCompilerRow(compiler: GoCompilerUi, onRemove: () -> Unit) {
    val delete = stringResource(R.string.delete)
    KitRow(
        title = stringResource(R.string.go_app_compiler),
        supporting = kitFacts(
            storageSize(compiler.byteCount),
            when (compiler.errorId) {
                "" -> stringResource(R.string.go_app_tools_kept_device)
                Sdk.SidecarGoAppErrorNotAllowed -> stringResource(R.string.go_app_compiler_busy)
                Sdk.SidecarStaleOffline -> stringResource(R.string.connected_apps_unconfirmed)
                else -> kitFacts(stringResource(R.string.go_app_error_failed), pageName(compiler.errorText))
            },
        ),
        end = when {
            compiler.removing -> KitEnd.Busy(delete)
            compiler.canRemove -> KitEnd.Act(KitAction(delete, danger = true, onClick = onRemove))
            else -> KitEnd.None
        },
    )
}
