package com.bringyour.network.ui.account.storage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.account.cloud.cloudError
import com.bringyour.network.ui.account.cloud.cloudName
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitConfirm
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitStatus
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarStorageEnclaveSnapshot
import com.bringyour.sdk.SidecarStorageEnclaveViewController
import com.bringyour.sdk.SidecarStorageOtherHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * The network's storage in an enclave of the person's own that is locked, or
 * has to be left by a day (sdk, sidecar_storage_enclave_view_controller.go).
 * The sdk's own words for an error are never shown.
 */
@Immutable
internal data class StorageEnclaveUi(
    // an Sdk.SidecarStorageEnclave*, "" where there is nothing to say
    val stateId: String = "",
    // an Sdk.SidecarCloud*, "" where this device doesn't know it
    val cloudId: String = "",
    // its page among the cloud machines, "" for one that this device doesn't manage
    val machineKey: String = "",
    val canUnlock: Boolean = false,
    val isUnlocking: Boolean = false,
    val needsSignIn: Boolean = false,
    // an Sdk.SidecarSignInPage*, "" while no browser is asked
    val signInPageId: String = "",
    // the day it can't be opened after, 0 for none known
    val endsAtMillis: Long = 0,
    // the storage has to be moved out by then, whatever else is said of it
    val alsoMoveOut: Boolean = false,
    // an Sdk.SidecarStorageEnclaveError* or an Sdk.SidecarCloudError*, "" for none
    val errorId: String = "",
    // the device that our servers have as the one with the storage and that this one never heard of, null for none
    val otherHolder: OtherHolder? = null,
) {
    /** Unlock has its place: it can be pressed, or is under way. */
    val unlocks: Boolean get() = canUnlock || isUnlocking

    /** Whether there is a sentence for it: none for a state that this app doesn't know, nor where the sentence needs a cloud or a day that this device doesn't. */
    val says: Boolean
        get() = when (stateId) {
            Sdk.SidecarStorageEnclaveLockedElsewhere -> true
            Sdk.SidecarStorageEnclaveLocked, Sdk.SidecarStorageEnclaveOpening, Sdk.SidecarStorageEnclaveReady, Sdk.SidecarStorageEnclaveSilent ->
                cloudId.isNotEmpty()
            Sdk.SidecarStorageEnclaveEnding, Sdk.SidecarStorageEnclaveMoveOut, Sdk.SidecarStorageEnclaveEnded -> cloudId.isNotEmpty() && endsAtMillis != 0L
            else -> false
        }
}

internal fun storageEnclaveController(controller: SidecarStorageEnclaveViewController) =
    object : KitController<SidecarStorageEnclaveSnapshot, StorageEnclaveUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarStorageEnclaveSnapshot? = controller.snapshot?.takeIf { it.version != version }
        override fun version(snapshot: SidecarStorageEnclaveSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarStorageEnclaveSnapshot, previous: StorageEnclaveUi?) = StorageEnclaveUi(
            stateId = snapshot.stateId,
            cloudId = snapshot.cloudId,
            machineKey = snapshot.machineKey,
            canUnlock = snapshot.canUnlock,
            isUnlocking = snapshot.isUnlocking,
            needsSignIn = snapshot.needsSignIn,
            signInPageId = snapshot.signInPageId,
            endsAtMillis = snapshot.endsAtMillis,
            alsoMoveOut = snapshot.alsoMoveOut,
            errorId = snapshot.errorId,
            otherHolder = otherHolder(snapshot.otherHolder),
        )
    }

internal interface StorageEnclaveActions {
    /** Reads it again now, which its controller does by itself once a minute. */
    fun refresh() = Unit

    /** The person's yes, from their press alone. */
    fun unlock() = Unit
    fun signIn() = Unit
    fun cancelSignIn() = Unit
    fun cancelHolderLost() = Unit
    fun confirmHolderLost(key: String) = Unit
}

internal typealias StorageEnclavePage = SidecarPage<*, SidecarStorageEnclaveViewController, StorageEnclaveUi>

internal fun ViewModel.storageEnclavePage(host: SidecarHost, access: SidecarSdkAccess, wanted: Boolean = true): StorageEnclavePage =
    sidecarPage(host, access, { sidecar, api -> if (wanted) sidecar.openStorageEnclaveViewController(api) else null }, ::storageEnclaveController)

/** For the first page, which has no storage of its own to show. */
@HiltViewModel
internal class StorageEnclaveViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val enclave = storageEnclavePage(host, access)
}

/** What a press on [page]'s line does: the sdk asks for the device's lock or the passkey itself. */
@Composable
internal fun rememberEnclaveActions(page: StorageEnclavePage): StorageEnclaveActions = remember(page) {
    object : StorageEnclaveActions {
        override fun refresh() {
            page.controller?.refresh()
        }

        override fun unlock() {
            page.controller?.unlock()
        }

        override fun signIn() {
            page.controller?.signIn()
        }

        override fun cancelSignIn() {
            page.controller?.cancelSignIn()
        }

        override fun cancelHolderLost() {
            page.controller?.cancelHolderLost()
        }

        override fun confirmHolderLost(key: String) {
            page.controller?.confirmHolderLost(key)
        }
    }
}

/**
 * One line with one button while the enclave that has the storage is locked,
 * doesn't answer or ends, and under it, where the storage has to be out by a
 * day, that line with its own button. It can't be closed. It draws nothing
 * where there is nothing to say.
 *
 * [onMove] opens the move to another place, and [onMachine] the computer's own
 * page; each is null where the page around it has no way there. With
 * [unlocksHere] false the page has the button for it already.
 */
@Composable
internal fun StorageEnclaveLine(
    ui: StorageEnclaveUi,
    actions: StorageEnclaveActions,
    onMove: (() -> Unit)?,
    onMachine: ((key: String) -> Unit)?,
    unlocksHere: Boolean = true,
) {
    if (!ui.says) return
    val cloud = cloudName(ui.cloudId)
    val moveOut = stringResource(R.string.enclave_reopen_move_out, cloud, storageDay(ui.endsAtMillis))
    val line = when (ui.stateId) {
        Sdk.SidecarStorageEnclaveLocked -> stringResource(R.string.enclave_reopen_locked, cloud)
        Sdk.SidecarStorageEnclaveLockedElsewhere -> stringResource(R.string.enclave_reopen_locked_elsewhere)
        Sdk.SidecarStorageEnclaveOpening -> stringResource(R.string.enclave_reopen_opening, cloud)
        Sdk.SidecarStorageEnclaveReady -> stringResource(R.string.enclave_reopen_ready, cloud)
        Sdk.SidecarStorageEnclaveSilent -> stringResource(R.string.enclave_reopen_silent, cloud)
        Sdk.SidecarStorageEnclaveEnding -> stringResource(R.string.enclave_reopen_ending, cloud, storageDay(ui.endsAtMillis))
        Sdk.SidecarStorageEnclaveMoveOut -> moveOut
        Sdk.SidecarStorageEnclaveEnded -> stringResource(R.string.enclave_reopen_ended, cloud, storageDay(ui.endsAtMillis))
        else -> return
    }
    ui.otherHolder?.let {
        OtherHolderQuestion(it, busy = ui.isUnlocking, onKeep = actions::cancelHolderLost, onConfirm = actions::confirmHolderLost)
    }
    val error = enclaveError(ui)
    val move = onMove?.let { KitAction(stringResource(R.string.storage_move_title), onClick = it) }
    KitAttention(
        title = line,
        actions = emptyList(),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        details = {
            Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                if (error != null) KitText(error, KitType.detail, TextDanger)
                if (ui.stateId == Sdk.SidecarStorageEnclaveOpening) KitStatus(KitDot.Working, stringResource(R.string.cloud_state_starting))
                if (ui.signInPageId.isNotEmpty()) KitText(signInWords(ui.signInPageId), KitType.detail, TextMuted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(KitSpace.s)) {
                    when {
                        ui.signInPageId.isNotEmpty() ->
                            KitButton(KitAction(stringResource(R.string.cancel), onClick = actions::cancelSignIn), KitWeight.Secondary)
                        ui.needsSignIn ->
                            KitButton(KitAction(stringResource(R.string.enclave_reopen_sign_in, cloud), onClick = actions::signIn), KitWeight.Secondary)
                        ui.unlocks && unlocksHere -> KitButton(
                            KitAction(
                                stringResource(
                                    if (ui.stateId == Sdk.SidecarStorageEnclaveEnding) R.string.enclave_reopen_update else R.string.enclave_reopen_unlock,
                                ),
                                onClick = actions::unlock,
                            ),
                            KitWeight.Secondary,
                            busy = ui.isUnlocking,
                        )
                    }
                    if (move != null && ui.stateId == Sdk.SidecarStorageEnclaveMoveOut) KitButton(move, KitWeight.Secondary)
                    if (onMachine != null && ui.machineKey.isNotEmpty()) {
                        KitButton(KitAction(stringResource(R.string.cloud_machines_title)) { onMachine(ui.machineKey) }, KitWeight.Text)
                    }
                }
                if (ui.alsoMoveOut && ui.cloudId.isNotEmpty() && ui.endsAtMillis != 0L) {
                    KitText(moveOut, KitType.body, TextPrimary)
                    if (move != null) KitButton(move, KitWeight.Secondary)
                }
            }
        },
    )
}

@Composable
private fun signInWords(pageId: String): String =
    stringResource(if (pageId == Sdk.SidecarSignInPageNotOpened) R.string.cloud_error_no_browser else R.string.team_sso_finish_in_browser)

/** Why the last try didn't open it, null for none. What isn't of the storage is said as on the machine's own page. */
@Composable
private fun enclaveError(ui: StorageEnclaveUi): String? = when (ui.errorId) {
    "" -> null
    // the dialog asks about it while it is open
    Sdk.SidecarStorageEnclaveErrorOtherHolder -> if (ui.otherHolder == null) stringResource(R.string.storage_other_holder_kept) else null
    Sdk.SidecarStorageEnclaveErrorOlder -> stringResource(R.string.enclave_reopen_error_older)
    Sdk.SidecarStorageEnclaveErrorOther -> stringResource(R.string.enclave_reopen_error_other)
    Sdk.SidecarStorageEnclaveErrorSigner -> stringResource(R.string.enclave_reopen_error_signer)
    Sdk.SidecarStorageEnclaveErrorMoved -> stringResource(R.string.enclave_reopen_error_moved)
    Sdk.SidecarStorageEnclaveErrorDone, Sdk.SidecarStorageEnclaveErrorLate -> stringResource(R.string.enclave_reopen_error_again)
    Sdk.SidecarCloudErrorEvidence -> stringResource(R.string.enclave_reopen_error_evidence)
    else -> cloudError(ui.errorId, "", ui.cloudId)
}

/** The device that the one question of three pages is about (sdk, SidecarStorageOtherHolder). */
@Immutable
internal data class OtherHolder(
    // what the yes names: another device is another question
    val key: String,
    // "" for none
    val name: String,
    val shortId: String,
    // when it joined the network, 0 where nobody knows
    val sinceMillis: Long = 0,
)

internal fun otherHolder(holder: SidecarStorageOtherHolder?): OtherHolder? =
    holder?.let { OtherHolder(it.key, it.name, it.shortId, it.sinceMillis) }

/**
 * Whether the person still has a device that this one never heard of, which
 * has the storage. Keeping it has the focus, and is what back and a tap
 * outside do.
 */
@Composable
internal fun OtherHolderQuestion(holder: OtherHolder, busy: Boolean, onKeep: () -> Unit, onConfirm: (key: String) -> Unit) {
    val name = if (holder.name.isEmpty()) stringResource(R.string.storage_other_holder_unnamed, holder.shortId) else pageName(holder.name)
    val title = stringResource(R.string.storage_other_holder_title, name)
    val body = if (holder.sinceMillis == 0L) {
        stringResource(R.string.storage_other_holder_body_undated, name)
    } else {
        stringResource(R.string.storage_other_holder_body, name, storageDay(holder.sinceMillis))
    }
    val loss = stringResource(R.string.storage_other_holder_loss)
    KitConfirm(
        title = title,
        body = body,
        confirm = KitAction(stringResource(R.string.storage_other_holder_confirm), danger = true) { onConfirm(holder.key) },
        onDismiss = onKeep,
        busy = busy,
        request = listOf(holder.key, title, body, loss).joinToString("\n"),
        cancel = stringResource(R.string.storage_other_holder_keep),
    ) { KitText(loss, KitType.body, TextPrimary) }
}
