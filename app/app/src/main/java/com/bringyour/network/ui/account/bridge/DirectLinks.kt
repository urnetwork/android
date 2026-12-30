package com.bringyour.network.ui.account.bridge

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarDirectLinksSnapshot
import com.bringyour.sdk.SidecarDirectLinksViewController

/** Whether the devices of this network connect straight to each other (sdk, SidecarDirectLinksSnapshot). */
@Immutable
internal data class DirectLinksUi(
    val read: PageRead,
    val on: Boolean,
    // off while a change is being saved, too
    val canChange: Boolean,
    val isFixed: Boolean,
    val errorId: String,
    val saving: Boolean = false,
)

internal fun directLinksController(controller: SidecarDirectLinksViewController) = object : KitController<SidecarDirectLinksSnapshot, DirectLinksUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarDirectLinksSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarDirectLinksSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarDirectLinksSnapshot, previous: DirectLinksUi?) = DirectLinksUi(
        read = snapshot.read.toPage(),
        on = snapshot.on,
        canChange = snapshot.canChange && !snapshot.saving,
        isFixed = snapshot.isFixed,
        errorId = snapshot.errorId.orEmpty(),
        saving = snapshot.saving,
    )
}

/** What stands with the page's own words: they are read as the list is composed, not in it. */
internal class DirectLinksShown(val ui: DirectLinksUi, val note: String?, val onChange: (Boolean) -> Unit)

@Composable
internal fun directLinksShown(ui: DirectLinksUi?, onChange: (Boolean) -> Unit): DirectLinksShown? {
    if (ui?.read?.shown?.body != KitBody.Content) return null
    val note = directLinksError(ui.errorId) ?: R.string.direct_links_admin.takeIf { ui.isFixed }
    return DirectLinksShown(ui, note?.let { stringResource(it) }, onChange)
}

/** The switch in its own group under the devices, for as long as how it stands is known. */
internal fun KitColumnScope.directLinks(shown: DirectLinksShown?) {
    if (shown == null) return
    val ui = shown.ui
    group("direct-links") {
        KitRow(
            title = stringResource(R.string.direct_links_title),
            supporting = stringResource(if (ui.on) R.string.direct_links_on else R.string.direct_links_off),
            end = KitEnd.Switch(ui.on, shown.onChange, busy = ui.saving),
            enabled = ui.canChange,
        )
    }
    shown.note?.let { note(it, key = "direct-links-note", tone = if (ui.errorId.isEmpty()) KitTone.Neutral else KitTone.Danger) }
}

/** Why a change wasn't made, null for none. A reason this app doesn't know has the general sentence. */
internal fun directLinksError(errorId: String): Int? = when (errorId) {
    "" -> null
    Sdk.SidecarDirectLinksErrorOffline -> R.string.direct_links_error_offline
    Sdk.SidecarDirectLinksErrorRole -> R.string.direct_links_admin
    else -> R.string.direct_links_error_failed
}
