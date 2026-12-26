package com.bringyour.network.ui.login

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.bot.balance.PlansKept
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitHolder
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarDeletedNetworkSnapshot
import com.bringyour.sdk.SidecarDeletedNetworkViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** An account or a team that was deleted, and what this phone still has of it: the sdk's SidecarDeletedNetworkSnapshot. */
@Immutable
internal data class DeletedNetworkUi(
    // Sdk.SidecarDeletedNetwork*, SidecarDeletedNetworkNone where nothing shows
    val stateId: String,
    val kindId: String,
    // names it for each act, so that a tap never means another than the one the person read about
    val key: String,
    val networkName: String,
    // Sdk.SidecarDeletedNetworkUnsaved*, with the sessions whose work is saved nowhere else and those nobody could read
    val unsavedId: String = Sdk.SidecarDeletedNetworkUnsavedNone,
    val unsavedSessions: Int = 0,
    val unreadSessions: Int = 0,
    // the changes made here that no storage has, and whether there may be more that nobody could count
    val unsavedChanges: Int = 0,
    val changesUnread: Boolean = false,
    val canErase: Boolean = false,
) {
    val shows: Boolean get() = stateId != Sdk.SidecarDeletedNetworkNone
}

/** The sdk's controller of it, which decides what shows. It runs while a sign-in screen does, signed in or not. */
@HiltViewModel
internal class DeletedNetworkViewModel @Inject constructor(
    @ApplicationContext context: Context,
    access: SidecarSdkAccess,
) : ViewModel() {
    private val kept = PlansKept(context)
    private val controller = access.openDeletedNetwork()

    val page: KitHolder<*, DeletedNetworkUi>? =
        controller?.let { KitHolder(viewModelScope, deletedNetworkController(it)) }?.also(::addCloseable)

    fun erase(key: String) {
        // the app's own part, which it finds by the network's id
        controller?.snapshot?.takeIf { it.key == key && it.canErase }?.let { kept.eraseNetwork(it.networkId) }
        controller?.erase(key)
    }

    fun dismiss(key: String) {
        controller?.dismiss(key)
    }
}

private fun deletedNetworkController(controller: SidecarDeletedNetworkViewController) =
    object : KitController<SidecarDeletedNetworkSnapshot, DeletedNetworkUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarDeletedNetworkSnapshot? = controller.snapshot?.takeIf { it.version != version }
        override fun version(snapshot: SidecarDeletedNetworkSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarDeletedNetworkSnapshot, previous: DeletedNetworkUi?) = DeletedNetworkUi(
            stateId = snapshot.stateId,
            kindId = snapshot.kindId,
            key = snapshot.key,
            networkName = snapshot.networkName,
            unsavedId = snapshot.unsavedId,
            unsavedSessions = snapshot.unsavedSessionCount.toInt(),
            unreadSessions = snapshot.unreadSessionCount.toInt(),
            unsavedChanges = snapshot.unsavedChangeCount.toInt(),
            changesUnread = snapshot.changesUnread,
            canErase = snapshot.canErase,
        )
    }
