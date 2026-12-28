package com.bringyour.network.ui.burner.forwarding

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.bringyour.network.R
import com.bringyour.network.ui.burner.MailTask
import com.bringyour.network.ui.burner.mailChangeRefusal
import com.bringyour.network.ui.burner.toUi
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitMore
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMailForwardingSnapshot
import com.bringyour.sdk.SidecarMailForwardingViewController

/** The one address outside the network that gets copies of new mail (sdk, sidecar_mail_forwarding_view_controller.go). */
@Immutable
internal data class ForwardingUi(
    val read: PageRead,
    // an Sdk.SidecarMailForwarding* state, "" until it was read
    val stateId: String = "",
    val to: String = "",
    // an Sdk.SidecarMailForwarding* reason, "" while it is not paused
    val pausedReasonId: String = "",
    val todayCount: Int = 0,
    val limitCount: Int = 0,
    val leftCount: Int = 0,
    // the one in the field
    val address: String = "",
    val addressInvalid: Boolean = false,
    val sources: List<ForwardingSource> = emptyList(),
    val moreSources: KitMore = KitMore.End,
    val canSearch: Boolean = false,
    val query: String = "",
    // the address a code waits for, "" for none
    val codeTo: String = "",
    val triesLeft: Int = 0,
    val canSendCode: Boolean = false,
    val canConfirm: Boolean = false,
    val canSave: Boolean = false,
    val canTurnOff: Boolean = false,
    val task: MailTask = MailTask(),
    // an Sdk.SidecarMailForwardingTask*: what [task] was
    val taskKind: String = "",
) {
    override fun toString() = "Forwarding"
}

@Immutable
internal data class ForwardingSource(
    override val key: String,
    // the person's own name for it, "" for none
    val name: String,
    val address: String,
    val on: Boolean,
) : KitRowValue {
    override fun toString() = "ForwardingSource"
}

internal fun forwardingController(controller: SidecarMailForwardingViewController) =
    object : KitController<SidecarMailForwardingSnapshot, ForwardingUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarMailForwardingSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarMailForwardingSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarMailForwardingSnapshot, previous: ForwardingUi?) = ForwardingUi(
            read = snapshot.read.toPage(),
            stateId = snapshot.stateId,
            to = snapshot.to,
            pausedReasonId = snapshot.pausedReasonId,
            todayCount = snapshot.todayCount.toInt(),
            limitCount = snapshot.limitCount.toInt(),
            leftCount = snapshot.leftCount.toInt(),
            address = snapshot.address,
            addressInvalid = snapshot.addressInvalid,
            sources = snapshot.list.rows(previous?.sources, snapshot.sources::get) {
                ForwardingSource(it.key, it.name, it.address, it.on)
            },
            moreSources = kitMore(snapshot.list.hasOlder, snapshot.list.older),
            canSearch = snapshot.canSearch,
            query = snapshot.query,
            codeTo = snapshot.codeTo,
            triesLeft = snapshot.triesLeft.toInt(),
            canSendCode = snapshot.canSendCode,
            canConfirm = snapshot.canConfirm,
            canSave = snapshot.canSave,
            canTurnOff = snapshot.canTurnOff,
            task = snapshot.task?.toUi() ?: MailTask(),
            taskKind = snapshot.taskKind,
        )
    }

/** The value of the row that leads to the page, null while it isn't known. */
@StringRes
internal fun forwardingStateWord(stateId: String): Int? = when (stateId) {
    Sdk.SidecarMailForwardingOff -> R.string.off
    Sdk.SidecarMailForwardingOn -> R.string.on
    Sdk.SidecarMailForwardingPaused -> R.string.burner_paused
    else -> null
}

/** Why what was asked for wasn't done. */
@StringRes
internal fun forwardingRefusal(errorId: String): Int = when (errorId) {
    Sdk.SidecarMailErrorForwardAddress -> R.string.burner_forwarding_error_address
    Sdk.SidecarMailErrorForwardCode -> R.string.burner_forwarding_error_code
    Sdk.SidecarMailErrorForwardNoCode -> R.string.burner_forwarding_error_no_code
    Sdk.SidecarMailErrorForwardSource -> R.string.burner_forwarding_error_source
    Sdk.SidecarMailErrorForwardNotSent -> R.string.burner_forwarding_error_not_sent
    else -> mailChangeRefusal(errorId)
}
