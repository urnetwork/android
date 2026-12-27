package com.bringyour.network.ui.settings.devices

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarDeviceLetIn

/** What let a device into the network, as its log says it (sidecar_device_let_in.go). The names are other people's words. */
@Immutable
internal data class DeviceLetIn(
    // an Sdk.SidecarLetIn*
    val wayId: String,
    val person: String = "",
    val keyName: String = "",
    val role: String = "",
    // the key can still let devices in
    val keyStands: Boolean = false,
)

internal fun SidecarDeviceLetIn.toUi() = DeviceLetIn(wayId, person, keyName, role, keyStands)

/** Its lines, for under a device's name; none for a way that this build has no words for. */
@Composable
internal fun deviceLetInLines(letIn: DeviceLetIn): List<String> = when (letIn.wayId) {
    Sdk.SidecarLetInFirst -> listOf(stringResource(R.string.device_let_in_first))
    Sdk.SidecarLetInOwn -> listOf(stringResource(R.string.device_let_in_own))
    Sdk.SidecarLetInPerson -> listOf(stringResource(R.string.device_let_in_person, pageAddress(letIn.person)))
    Sdk.SidecarLetInKey -> listOfNotNull(
        stringResource(
            R.string.device_let_in_key,
            if (letIn.keyName.isEmpty()) stringResource(R.string.team_key_unnamed) else pageName(letIn.keyName),
            pageAddress(letIn.person),
        ),
        if (letIn.role.isEmpty()) null else stringResource(R.string.device_let_in_role, pageName(letIn.role)),
        if (letIn.keyStands) stringResource(R.string.device_let_in_key_stands) else null,
    )
    else -> emptyList()
}
