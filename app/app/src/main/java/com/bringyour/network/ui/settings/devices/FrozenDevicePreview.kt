package com.bringyour.network.ui.settings.devices

import com.bringyour.sdk.SidecarDeviceList
import com.bringyour.sdk.SidecarRevokePlan

/** Copies the frozen GetDevices answer before leaving its worker. The caller must prove its native actor first. */
internal fun SidecarDeviceList.copyDeviceRows(): List<MemberDevice>? {
    val result = mutableListOf<MemberDevice>()
    for (index in 0L until len()) {
        val row = get(index) ?: return null
        result += MemberDevice(
            row.sidecarId?.idStr ?: return null, row.name.orEmpty(), row.getThis(), row.state ?: return null,
            row.readOnly, row.ephemeral, row.admittedMillis, row.lastChangeMillis,
        )
    }
    return result
}

/** Ordered values from PreviewRevokeDevice. A refusal has no plan and a plan has no refusal. */
internal fun SidecarRevokePlan.copyDevicePreview(): DevicePreview? {
    val code = code.orEmpty()
    if (code.isNotEmpty()) {
        if (planId != null) return null
        return DevicePreview.Refusal(code, message.orEmpty(), parksSelfPosition)
    }
    val nativeItems = items ?: return null
    val rows = mutableListOf<RevokeItem>()
    for (index in 0L until nativeItems.len()) {
        val item = nativeItems.get(index) ?: return null
        val bytes = item.id ?: return null
        rows += RevokeItem(item.effect ?: return null, item.kind ?: return null, item.name.orEmpty(), bytes.toHexString(), item.position)
    }
    return DevicePreview.Plan(planId?.idStr ?: return null, sidecarId?.idStr ?: return null,
        name.orEmpty(), reason ?: return null, sinceN, sinceMillis, rows, signatures, presence)
}
