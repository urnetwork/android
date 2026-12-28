package com.bringyour.network.ui.account.signout

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.bringyour.network.ui.bot.programs.strings
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitHolder
import com.bringyour.network.ui.settings.devices.InboxKeysLoss
import com.bringyour.network.ui.settings.devices.toUi
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarSignOutSnapshot
import com.bringyour.sdk.SidecarSignOutViewController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What signing this phone out of its network takes (sidecar_sign_out_view_controller.go). */
@Immutable
internal data class SignOutUi(
    // each yes names the version it was given to
    val version: Long,
    // Sdk.SidecarSignOutStep*
    val stepId: String,
    // Sdk.SidecarSignOutUnsaved*
    val unsavedId: String = "",
    val unsavedSessionCount: Int = 0,
    val unreadSessionCount: Int = 0,
    // the changes made here that the storage doesn't have, and whether there may be more that nobody could count
    val unsavedChangeCount: Int = 0,
    val changesUnread: Boolean = false,
    // what everyone may lose with this phone, and whether it can't tell
    val losses: List<InboxKeysLoss> = emptyList(),
    val lossesUnread: Boolean = false,
    // where the network's storage stays: a device by its name, or with URnetwork. Neither while that isn't known
    val storageDevice: String = "",
    val storageHosted: Boolean = false,
    // nothing could let the person in again
    val lastDevice: Boolean = false,
    val folderCount: Int = 0,
    val mailboxCount: Int = 0,
    val vaultCount: Int = 0,
    val byteCount: Long = 0,
    val otherNames: List<String> = emptyList(),
    val moreDeviceCount: Int = 0,
    val morePersonCount: Int = 0,
    // this device was removed from its network and still has the storage, and whether only our servers say so
    val removed: Boolean = false,
    val removedByServers: Boolean = false,
    // Sdk.SidecarSignOut* where it didn't go through
    val errorId: String = "",
)

/** The person's answers. A yes counts only for what the page showed as [SignOutUi.version]. */
internal interface SignOutActions {
    fun signOut(version: Long) = Unit
    fun deleteStorageAndSignOut(version: Long) = Unit
    fun leaveStorageAndSignOut(version: Long) = Unit
    fun signOutAndLeave(version: Long) = Unit
    fun tryAgain() = Unit
    fun cancel() = Unit
}

private fun signOutController(controller: SidecarSignOutViewController) = object : KitController<SidecarSignOutSnapshot, SignOutUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarSignOutSnapshot? = controller.snapshot?.takeIf { it.version != version }
    override fun version(snapshot: SidecarSignOutSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarSignOutSnapshot, previous: SignOutUi?): SignOutUi {
        val where = snapshot.where
        return SignOutUi(
            version = snapshot.version,
            stepId = snapshot.stepId,
            unsavedId = snapshot.unsavedId,
            unsavedSessionCount = snapshot.unsavedSessionCount.toInt(),
            unreadSessionCount = snapshot.unreadSessionCount.toInt(),
            unsavedChangeCount = snapshot.unsavedChangeCount.toInt(),
            changesUnread = snapshot.changesUnread,
            losses = snapshot.lostInboxes.toUi(),
            lossesUnread = snapshot.lossesUnread,
            storageDevice = where?.holderName.orEmpty(),
            storageHosted = where?.id == Sdk.SidecarStorageWhereHosted,
            lastDevice = snapshot.lastDevice,
            folderCount = snapshot.folderCount.toInt(),
            mailboxCount = snapshot.mailboxCount.toInt(),
            vaultCount = snapshot.vaultCount.toInt(),
            byteCount = snapshot.byteCount,
            otherNames = snapshot.otherNames?.strings().orEmpty(),
            moreDeviceCount = snapshot.moreDeviceCount.toInt(),
            morePersonCount = snapshot.morePersonCount.toInt(),
            removed = snapshot.removed,
            removedByServers = snapshot.removedByServers,
            errorId = snapshot.errorId,
        )
    }
}

/**
 * The sign-out of this phone, from its question to its end (owner decision 1187). The application holds it, not a
 * screen: once the person said yes, the app signs out of itself as soon as the phone is out of its network, also where
 * no screen shows any more. Main thread.
 */
@Stable
internal class SidecarSignOut(
    private val scope: CoroutineScope,
    // null where this app has no sidecar to ask
    private val open: () -> SidecarSignOutViewController?,
) : SignOutActions {
    private var holder: KitHolder<*, SignOutUi>? by mutableStateOf(null)
    private var controller: SidecarSignOutViewController? = null
    private var following: Job? = null
    private var stayed: () -> Unit = {}

    /** What the question shows, null while nothing is asked. */
    val ui: SignOutUi? get() = holder?.snapshot?.takeIf { it.stepId != Sdk.SidecarSignOutStepNone && it.stepId != Sdk.SidecarSignOutStepDone }

    /**
     * Asks the person, unless a question is up. Where they [confirmed] already what they do, as on Sessions or before a
     * switch of networks, it asks only about what would be lost or left here (owner decision 1250). [signedOut] signs the
     * app itself out: at once where this phone is in no network. [stayed] hears that the person kept everything as it is.
     */
    fun begin(confirmed: Boolean = false, stayed: () -> Unit = {}, signedOut: () -> Unit) {
        if (controller != null) return stayed()
        val opened = open() ?: return signedOut()
        val held = KitHolder(scope, signOutController(opened))
        controller = opened
        holder = held
        this.stayed = stayed
        // the question has the words for a device that was removed, with the export beside them
        opened.setShowsRemoved(true)
        // it goes on behind the app too
        held.start()
        following = scope.launch {
            snapshotFlow { held.snapshot?.stepId == Sdk.SidecarSignOutStepDone }.first { it }
            end()
            signedOut()
        }
        if (confirmed) opened.askIfAnythingIsLost() else opened.ask()
    }

    /** Whoever was asked is signed in no more, as after a sign-in that ended by itself. */
    fun forget() = end()

    private fun end() {
        controller = null
        stayed = {}
        holder?.close()
        holder = null
        // last: the end of a sign-out that is done runs in it
        following?.cancel()
        following = null
    }

    override fun signOut(version: Long) {
        controller?.signOut(version)
    }

    override fun deleteStorageAndSignOut(version: Long) {
        controller?.deleteStorageAndSignOut(version)
    }

    override fun leaveStorageAndSignOut(version: Long) {
        controller?.leaveStorageAndSignOut(version)
    }

    override fun signOutAndLeave(version: Long) {
        controller?.signOutAndLeave(version)
    }

    override fun tryAgain() {
        controller?.tryAgain()
    }

    /** Everything stays as it is. Nothing once the sign-out is on its way. */
    override fun cancel() {
        if (controller == null || ui?.stepId == Sdk.SidecarSignOutStepSigningOut) return
        val kept = stayed
        end()
        kept()
    }
}
