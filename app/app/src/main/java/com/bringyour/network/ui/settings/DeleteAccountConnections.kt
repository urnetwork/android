package com.bringyour.network.ui.settings

import androidx.compose.runtime.Immutable
import com.bringyour.network.ConflatedSnapshot
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.openLiveReadings
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarAccountSignInsSnapshot
import com.bringyour.sdk.SidecarAccountSignInsViewController
import com.bringyour.sdk.Sub
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine

/** One sign-in at another company that the deletion ends. */
@Immutable
internal data class DeletionSignIn(
    // the connection's name, or the company of a plan's login
    val name: String,
    val account: String,
    // where the person removes URnetwork themselves, "" where the company needs none
    val page: String,
)

/**
 * What the question before the deletion says of the sign-ins at other
 * companies, whose credentials are on the person's own devices alone
 * (sidecar_account_sign_ins_view_controller.go).
 */
@Immutable
internal data class DeleteAccountConnections(
    // an Sdk.SidecarAccountSignIns*
    val stateId: String,
    val signIns: List<DeletionSignIn> = emptyList(),
    val canDelete: Boolean = false,
    // some may stand after it, and the person can go on without them
    val canDeleteAnyway: Boolean = false,
) {
    companion object {
        /** There is none, or this device runs no Sidecar that could hold one. */
        val None = DeleteAccountConnections(Sdk.SidecarAccountSignInsNone, canDelete = true)
        val Reading = DeleteAccountConnections(Sdk.SidecarAccountSignInsReading)

        fun of(snapshot: SidecarAccountSignInsSnapshot) = DeleteAccountConnections(
            snapshot.stateId,
            sdkValues(snapshot.signIns.len(), snapshot.signIns::get) { DeletionSignIn(it.name, it.account, it.pageUrl) },
            snapshot.canDelete,
            snapshot.canDeleteAnyway,
        )
    }
}

/** The sdk's controller of them for one opening of the question; null on a device that holds none. Main thread, and on [scope]'s. */
internal class AccountDeletionConnections(
    scope: CoroutineScope,
    private val controller: SidecarAccountSignInsViewController?,
    publish: (DeleteAccountConnections) -> Unit,
) {
    private var sub: Sub? = null
    private val readings: ConflatedSnapshot<DeleteAccountConnections>? = controller?.let { opened ->
        openLiveReadings(
            scope = scope,
            readContext = Dispatchers.Default,
            read = { DeleteAccountConnections.of(opened.snapshot) },
            publish = publish,
            subscribe = { request -> sub = opened.addListener { request() } },
            start = {},
        )
    }

    init {
        if (controller == null) publish(DeleteAccountConnections.None)
    }

    /** Ends the sign-ins that the question lists. Answers whether the account may be deleted now, and nothing once this is closed. */
    suspend fun end(anyway: Boolean): Boolean {
        val controller = controller ?: return true
        return suspendCancellableCoroutine { waiting ->
            controller.end(anyway) { mayDelete -> if (waiting.isActive) waiting.resume(mayDelete) }
        }
    }

    fun close() {
        sub?.close()
        readings?.close()
        controller?.close()
    }
}
