package com.bringyour.network.ui.account.bridge

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarBridgeProviderKeys

/** Whether the enclave's agents may use the person's provider keys (sdk, sidecar_bridge_provider_keys.go). */
@Immutable
internal data class BridgeProviderKeysUi(
    val isOn: Boolean = false,
    val canChange: Boolean = false,
    // an Sdk.SidecarBridgeStep*, "" for none
    val stepId: String = "",
    // what the person reads before it goes on, "" for the question alone
    val warningId: String = "",
    // an Sdk.SidecarComputeError*
    val errorId: String = "",
)

internal fun bridgeProviderKeys(keys: SidecarBridgeProviderKeys) = BridgeProviderKeysUi(keys.isOn, keys.canChange, keys.stepId, keys.warningId, keys.errorId)

@Composable
internal fun BridgeProviderKeysRow(keys: BridgeProviderKeysUi, onSet: (on: Boolean) -> Unit) {
    val title = stringResource(R.string.provider_keys_title)
    KitRow(
        title = title,
        supporting = stringResource(
            when {
                keys.stepId != Sdk.SidecarBridgeStepFailed -> R.string.bridge_enclave_keys_note
                keys.errorId == Sdk.SidecarComputeErrorOffline -> R.string.compute_pay_offline
                else -> R.string.compute_launch_failed
            },
        ),
        end = if (keys.stepId == Sdk.SidecarBridgeStepWorking) KitEnd.Busy(title) else KitEnd.Switch(keys.isOn, onSet),
        enabled = keys.canChange || keys.stepId == Sdk.SidecarBridgeStepWorking,
    )
}

/** What the agents may spend and who could read the keys, before the switch goes on. */
@Composable
internal fun BridgeProviderKeysConfirm(keys: BridgeProviderKeysUi?, onConfirm: () -> Unit, onCancel: () -> Unit) {
    if (keys?.stepId != Sdk.SidecarBridgeStepConfirm) return
    KitConfirm(
        title = stringResource(R.string.bridge_enclave_keys_title),
        body = listOfNotNull(
            stringResource(R.string.bridge_enclave_keys_body),
            if (keys.warningId == Sdk.SidecarBridgeProviderKeysCathedral) stringResource(R.string.bridge_enclave_keys_cathedral) else null,
        ).joinToString("\n\n"),
        confirm = KitAction(stringResource(R.string.settings_confirm_do), onClick = onConfirm),
        onDismiss = onCancel,
    )
}
