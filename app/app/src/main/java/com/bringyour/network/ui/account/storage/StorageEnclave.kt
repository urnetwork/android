package com.bringyour.network.ui.account.storage

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.account.cloud.cloudError
import com.bringyour.network.ui.account.cloud.cloudName
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarStorageEnclaveSnapshot
import com.bringyour.sdk.SidecarStorageEnclaveViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * The network's storage in an enclave in the person's own cloud (owner
 * decision 1620; sdk, sidecar_storage_enclave_view_controller.go): its cloud
 * restarts such a computer by itself, and its disk then stays locked until a
 * device of the Owner's opens it. The sdk decides what is said and what can be
 * pressed. [stateId] is an Sdk.SidecarStorageEnclave*, "" for nothing to say.
 */
@Immutable
internal data class StorageEnclaveUi(
    val stateId: String = "",
    // "" where this device doesn't know it
    val cloudId: String = "",
    // its page among the person's cloud machines, "" for none here
    val machineKey: String = "",
    val canUnlock: Boolean = false,
    // the press is on its way, or waits for the person at this phone
    val isUnlocking: Boolean = false,
    val needsSignIn: Boolean = false,
    // 0 for not known
    val endsAtMillis: Long = 0,
    // that it has to be moved out stands under the state's own line too
    val alsoMoveOut: Boolean = false,
    // why the last try didn't open it: an Sdk.SidecarStorageEnclaveError* or an Sdk.SidecarCloudError*
    val errorId: String = "",
)

/** The one button of the line. */
internal enum class StorageEnclaveAct { Unlock, Update, SignIn, Move }

/** Null where there is nothing to press. */
internal val StorageEnclaveUi.act: StorageEnclaveAct?
    get() = when {
        stateId.isEmpty() -> null
        needsSignIn -> StorageEnclaveAct.SignIn
        canUnlock || isUnlocking -> if (stateId == Sdk.SidecarStorageEnclaveEnding) StorageEnclaveAct.Update else StorageEnclaveAct.Unlock
        stateId == Sdk.SidecarStorageEnclaveMoveOut || alsoMoveOut -> StorageEnclaveAct.Move
        else -> null
    }

/** What the line asks for. Unlock is the person's yes, from their press alone. */
internal interface StorageEnclaveActions {
    /** Reads it again now, which its controller does by itself once a minute. */
    fun refresh() = Unit
    fun unlock() = Unit
    fun signIn() = Unit
}

internal fun storageEnclaveController(controller: SidecarStorageEnclaveViewController) =
    object : KitController<SidecarStorageEnclaveSnapshot, StorageEnclaveUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarStorageEnclaveSnapshot? = controller.snapshot.takeIf { it.version != version }
        override fun version(snapshot: SidecarStorageEnclaveSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarStorageEnclaveSnapshot, previous: StorageEnclaveUi?) = StorageEnclaveUi(
            stateId = snapshot.stateId,
            cloudId = snapshot.cloudId,
            machineKey = snapshot.machineKey,
            canUnlock = snapshot.canUnlock,
            isUnlocking = snapshot.isUnlocking,
            needsSignIn = snapshot.needsSignIn,
            endsAtMillis = snapshot.endsAtMillis,
            alsoMoveOut = snapshot.alsoMoveOut,
            errorId = snapshot.errorId,
        )
    }

/** The line for Bot's first page, the storage's page and the page of a move. */
@HiltViewModel
internal class StorageEnclaveViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel(), StorageEnclaveActions {
    val enclave = sidecarPage(host, access, { sidecar, api -> sidecar.openStorageEnclaveViewController(api) }, ::storageEnclaveController)

    override fun refresh() {
        enclave.controller?.refresh()
    }

    override fun unlock() {
        enclave.controller?.unlock()
    }

    override fun signIn() {
        enclave.controller?.signIn()
    }
}

/** What it says now, read again each time the page comes back: what opens it can be another device's yes. */
@Composable
internal fun StorageEnclaveViewModel.shownEnclave(): StorageEnclaveUi? {
    LifecycleResumeEffect(enclave.controller) {
        enclave.controller?.refresh()
        onPauseOrDispose {}
    }
    return enclave.shown()
}

/** The card over a page, null where it says nothing. [machine] opens the computer's page by its key, and [move] the storage's move. */
@Composable
internal fun storageEnclaveNotice(viewModel: StorageEnclaveViewModel, machine: (key: String) -> Unit, move: () -> Unit): (@Composable () -> Unit)? {
    val enclave = viewModel.shownEnclave()
    return if (enclave == null || storageEnclaveWords(enclave).isEmpty()) null else ({ StorageEnclaveCard(enclave, viewModel, machine, move) })
}

/**
 * That the network's storage is closed in its enclave, or soon will be, with
 * the one button that helps. [offersUnlock] is false on a page that has the
 * button already, and [move] null on the page of the move itself.
 */
@Composable
internal fun StorageEnclaveCard(
    enclave: StorageEnclaveUi,
    actions: StorageEnclaveActions,
    machine: ((key: String) -> Unit)?,
    move: (() -> Unit)?,
    offersUnlock: Boolean = true,
) {
    val words = storageEnclaveWords(enclave)
    if (words.isEmpty()) return
    val act = when (enclave.act) {
        StorageEnclaveAct.Unlock -> if (!offersUnlock) null else KitAction(stringResource(R.string.enclave_reopen_unlock), enabled = enclave.canUnlock, onClick = actions::unlock)
        StorageEnclaveAct.Update -> KitAction(stringResource(R.string.enclave_reopen_update), enabled = enclave.canUnlock, onClick = actions::unlock)
        StorageEnclaveAct.SignIn -> KitAction(stringResource(R.string.enclave_reopen_sign_in, cloudName(enclave.cloudId)), onClick = actions::signIn)
        StorageEnclaveAct.Move -> move?.let { KitAction(stringResource(R.string.storage_move_title), onClick = it) }
        null -> null
    }
    val page = if (machine == null || enclave.machineKey.isEmpty()) null else KitAction(stringResource(R.string.cloud_machines_title)) { machine(enclave.machineKey) }
    KitAttention(words.first(), listOfNotNull(act, page), body = words.drop(1).joinToString("\n").ifEmpty { null })
}

/** The state's sentence and what stands under it. Empty where nothing is to be said, for a state that this app doesn't know, and where the sentence names a cloud that this device doesn't. */
@Composable
internal fun storageEnclaveWords(enclave: StorageEnclaveUi): List<String> {
    val line = storageEnclaveLine(enclave.stateId, enclave) ?: return emptyList()
    return listOfNotNull(
        line,
        if (enclave.alsoMoveOut) storageEnclaveLine(Sdk.SidecarStorageEnclaveMoveOut, enclave) else null,
        if (enclave.errorId.isEmpty()) null else storageEnclaveError(enclave.errorId, enclave.cloudId),
    )
}

@Composable
private fun storageEnclaveLine(stateId: String, enclave: StorageEnclaveUi): String? {
    if (stateId == Sdk.SidecarStorageEnclaveLockedElsewhere) return stringResource(R.string.enclave_reopen_locked_elsewhere)
    if (enclave.cloudId.isEmpty()) return null
    val cloud = cloudName(enclave.cloudId)
    val dated = storageEnclaveDatedWord(stateId)
    if (dated != 0) return if (enclave.endsAtMillis == 0L) null else stringResource(dated, cloud, storageDay(enclave.endsAtMillis))
    val word = storageEnclaveWord(stateId)
    return if (word == 0) null else stringResource(word, cloud)
}

/** The sentence of a state with the cloud's name in it, 0 for another one. */
@StringRes
internal fun storageEnclaveWord(stateId: String): Int = when (stateId) {
    Sdk.SidecarStorageEnclaveLocked -> R.string.enclave_reopen_locked
    Sdk.SidecarStorageEnclaveOpening -> R.string.enclave_reopen_opening
    Sdk.SidecarStorageEnclaveReady -> R.string.enclave_reopen_ready
    Sdk.SidecarStorageEnclaveSilent -> R.string.enclave_reopen_silent
    else -> 0
}

/** The same with a day in it too. */
@StringRes
internal fun storageEnclaveDatedWord(stateId: String): Int = when (stateId) {
    Sdk.SidecarStorageEnclaveEnding -> R.string.enclave_reopen_ending
    Sdk.SidecarStorageEnclaveMoveOut -> R.string.enclave_reopen_move_out
    Sdk.SidecarStorageEnclaveEnded -> R.string.enclave_reopen_ended
    else -> 0
}

/** Why the last try didn't open it: the app's words for each, never those that came with it. */
@Composable
internal fun storageEnclaveError(errorId: String, cloudId: String): String {
    val word = storageEnclaveErrorWord(errorId)
    return if (word == 0) cloudError(errorId, "", cloudId) else stringResource(word)
}

@StringRes
internal fun storageEnclaveErrorWord(errorId: String): Int = when (errorId) {
    Sdk.SidecarStorageEnclaveErrorOlder -> R.string.enclave_reopen_error_older
    Sdk.SidecarStorageEnclaveErrorOther -> R.string.enclave_reopen_error_other
    Sdk.SidecarStorageEnclaveErrorSigner -> R.string.enclave_reopen_error_signer
    Sdk.SidecarStorageEnclaveErrorMoved -> R.string.enclave_reopen_error_moved
    Sdk.SidecarStorageEnclaveErrorDone, Sdk.SidecarStorageEnclaveErrorLate -> R.string.enclave_reopen_error_again
    Sdk.SidecarCloudErrorEvidence -> R.string.enclave_reopen_error_evidence
    else -> 0
}
