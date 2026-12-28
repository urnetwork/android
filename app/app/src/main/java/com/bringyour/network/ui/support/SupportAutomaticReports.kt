package com.bringyour.network.ui.support

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.sdk.SidecarSupportAutomaticSnapshot
import com.bringyour.sdk.SidecarSupportAutomaticViewController

/** The person's grant of automatic failure reports for their network (§28.6, sidecar_support_automatic_view_controller.go). */
@Immutable
internal data class SupportAutomatic(
    // false until it is read, and on a device that keeps none: then there is no switch
    val shown: Boolean = true,
    val on: Boolean = false,
    // when it ends by itself, 0 while it is off
    val untilMillis: Long = 0,
    // the days it lasts once turned on
    val days: Int = 0,
    // the network's policy lets no such report go
    val networkOff: Boolean = false,
    val canSet: Boolean = false,
    // what the person set last wasn't kept
    val failed: Boolean = false,
)

internal fun supportAutomaticController(controller: SidecarSupportAutomaticViewController) =
    object : KitController<SidecarSupportAutomaticSnapshot, SupportAutomatic> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarSupportAutomaticSnapshot? = controller.snapshot
        override fun version(snapshot: SidecarSupportAutomaticSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarSupportAutomaticSnapshot, previous: SupportAutomatic?) = SupportAutomatic(
            snapshot.shown, snapshot.on, snapshot.untilMillis, snapshot.dayCount.toInt(), snapshot.networkOff, snapshot.canSet, snapshot.failed,
        )
    }

/** The switch, and what it lets go said before the person turns it on. */
@Composable
internal fun ColumnScope.SupportAutomaticContent(automatic: SupportAutomatic, onSet: (Boolean) -> Unit) {
    KitGroup(Modifier.padding(top = KitSpace.l)) {
        KitRow(
            title = stringResource(R.string.support_automatic),
            supporting = when {
                automatic.on -> stringResource(R.string.support_automatic_until, pageDate(automatic.untilMillis))
                automatic.networkOff -> stringResource(R.string.support_agents_policy)
                else -> null
            },
            enabled = automatic.canSet,
            end = KitEnd.Switch(automatic.on, onSet),
        )
    }
    KitNote(stringResource(R.string.support_automatic_detail, automatic.days), Modifier.padding(top = KitSpace.s))
}
