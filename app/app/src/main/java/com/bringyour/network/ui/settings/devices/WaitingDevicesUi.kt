package com.bringyour.network.ui.settings.devices

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.SidecarWaitingDevicesSnapshot
import com.bringyour.sdk.SidecarWaitingDevicesViewController

/** Other devices, "Waiting for approval": devices that were set up and aren't let in (sidecar_waiting_devices_view_controller.go). */
@Immutable
internal data class WaitingDevicesUi(
    val rows: List<WaitingDevice> = emptyList(),
    // the row whose request is being opened, "" for none
    val openingKey: String = "",
    // the request to show, and its device's key, "" for none
    val approvalId: String = "",
    val approvalKey: String = "",
    // an Sdk.SidecarWaitingDevice*, "" for none, and the name of the device it is about
    val errorId: String = "",
    val errorName: String = "",
) {
    val isShown: Boolean get() = rows.isNotEmpty() || errorId.isNotEmpty()
}

@Immutable
internal data class WaitingDevice(val key: String, val name: String, val addedMillis: Long, val browser: Boolean = false)

internal fun waitingDevicesController(controller: SidecarWaitingDevicesViewController) =
    object : KitController<SidecarWaitingDevicesSnapshot, WaitingDevicesUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarWaitingDevicesSnapshot? = controller.snapshot?.takeIf { it.version != version }
        override fun version(snapshot: SidecarWaitingDevicesSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarWaitingDevicesSnapshot, previous: WaitingDevicesUi?) = WaitingDevicesUi(
            rows = sdkValues(snapshot.rows.len(), snapshot.rows::get) { WaitingDevice(it.key, it.name, it.createdAtMillis, it.browser) },
            openingKey = snapshot.openingKey,
            approvalId = snapshot.approvalId,
            approvalKey = snapshot.approvalKey,
            errorId = snapshot.errorId,
            errorName = snapshot.errorName,
        )
    }
