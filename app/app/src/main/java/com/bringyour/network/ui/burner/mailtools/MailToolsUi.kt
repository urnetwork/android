package com.bringyour.network.ui.burner.mailtools

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitMore
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarMailToolsSnapshot
import com.bringyour.sdk.SidecarMailToolsViewController

/** The mail tools (B18; sdk, sidecar_mail_tools_view_controller.go). */
@Immutable
internal data class MailToolsUi(
    val read: PageRead,
    val inboxes: List<ToolsInbox> = emptyList(),
    val moreInboxes: KitMore = KitMore.End,
    val canSearch: Boolean = false,
    val query: String = "",
    // an Sdk.SidecarMailTools*, for the inbox that was chosen
    val target: String = "",
    val address: String = "",
    val name: String = "",
    val groupRepoId: String = "",
    val canClean: Boolean = false,
    val cleanupRead: PageRead,
    val cleanupCount: Int = 0,
    // what a model on the device may do by itself, and how many of its rules are on
    val canRule: Boolean = false,
    val rulesOnCount: Int = 0,
    // the mail of the network can go on to an address outside it, and an Sdk.SidecarMailForwarding* state
    val canForward: Boolean = false,
    val forwardingId: String = "",
    val calendarRead: PageRead,
    val calendars: List<LinkedCalendar> = emptyList(),
    // an Sdk.SidecarAutoApproval*, "" while it is not known
    val eventsModeId: String = "",
)

@Immutable
internal data class ToolsInbox(
    override val key: String,
    val name: String,
    val address: String,
    val groupRepoId: String,
) : KitRowValue

@Immutable
internal data class LinkedCalendar(
    val repoId: String,
    val label: String,
    val calendar: String,
    val host: String,
    val writable: Boolean,
    val isDefault: Boolean,
)

internal fun mailToolsController(controller: SidecarMailToolsViewController) =
    object : KitController<SidecarMailToolsSnapshot, MailToolsUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarMailToolsSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarMailToolsSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarMailToolsSnapshot, previous: MailToolsUi?) = MailToolsUi(
            read = snapshot.read.toPage(),
            inboxes = snapshot.list.rows(previous?.inboxes, snapshot.inboxes::get) {
                ToolsInbox(it.key, it.name, it.address, it.groupRepoId)
            },
            moreInboxes = kitMore(snapshot.list.hasOlder, snapshot.list.older),
            canSearch = snapshot.canSearch,
            query = snapshot.query,
            target = snapshot.target,
            address = snapshot.address,
            name = snapshot.name,
            groupRepoId = snapshot.groupRepoId,
            canClean = snapshot.canClean,
            cleanupRead = snapshot.cleanupRead.toPage(),
            cleanupCount = snapshot.cleanupCount.toInt(),
            canRule = snapshot.canRule,
            rulesOnCount = snapshot.rulesOnCount.toInt(),
            canForward = snapshot.canForward,
            forwardingId = snapshot.forwardingId,
            calendarRead = snapshot.calendarRead.toPage(),
            calendars = sdkValues(snapshot.calendars.len(), snapshot.calendars::get) {
                LinkedCalendar(it.repoId, it.label, it.calendar, it.host, it.writable, it.isDefault)
            },
            eventsModeId = snapshot.eventsModeId,
        )
    }
