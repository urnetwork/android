package com.bringyour.network.ui.settings.devices

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarInboxKeysLossList

/** A shared inbox, the Team's record or a project that may lose its keys with a device, for everyone (the sdk's SidecarInboxKeysLoss). */
@Immutable
internal data class InboxKeysLoss(
    // an Sdk.SidecarInboxKind*
    val kindId: String,
    // an Sdk.SidecarInboxKeys*
    val keysId: String,
    // a project's, "" where this device doesn't know it
    val name: String = "",
)

internal fun SidecarInboxKeysLossList?.toUi(): List<InboxKeysLoss> =
    this?.let { losses -> sdkValues(losses.len(), losses::get) { InboxKeysLoss(it.kindId, it.keysId, it.name) } }.orEmpty()

@Composable
internal fun inboxKeysName(kindId: String, name: String): String = name.ifEmpty { stringResource(inboxKind(kindId)) }

/** What becomes of it, and what to do first. */
@Composable
internal fun inboxKeysWords(kindId: String, keysId: String): String = stringResource(inboxKeys(kindId == Sdk.SidecarInboxKindMoved, keysId))

@StringRes
private fun inboxKind(kindId: String): Int = when (kindId) {
    Sdk.SidecarInboxKindAdmin -> R.string.inbox_keys_admin
    Sdk.SidecarInboxKindRecord -> R.string.inbox_keys_record
    Sdk.SidecarInboxKindMoved -> R.string.inbox_keys_moved
    else -> R.string.inbox_keys_group
}

@StringRes
private fun inboxKeys(moved: Boolean, keysId: String): Int = when (keysId) {
    Sdk.SidecarInboxKeysWaiting -> if (moved) R.string.inbox_keys_moved_waiting else R.string.inbox_keys_waiting
    Sdk.SidecarInboxKeysNobody -> if (moved) R.string.inbox_keys_moved_nobody else R.string.inbox_keys_nobody
    Sdk.SidecarInboxKeysUnread -> R.string.inbox_keys_moved_unread
    Sdk.SidecarInboxKeysUnhanded -> R.string.inbox_keys_unhanded
    else -> if (moved) R.string.inbox_keys_moved_others else R.string.inbox_keys_others
}

/** Each of them, whole. */
@Composable
internal fun InboxKeysLosses(losses: List<InboxKeysLoss>) = KitGroup {
    losses.forEach { KitRow(title = inboxKeysName(it.kindId, it.name), titleLines = KIT_WHOLE, supporting = inboxKeysWords(it.kindId, it.keysId)) }
}
