package com.bringyour.network.ui.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitHolder
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.shown
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarAccountRow
import com.bringyour.sdk.SidecarAccountRowsSnapshot
import com.bringyour.sdk.SidecarAccountRowsViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One row of Account's list with the five tabs (A1, sidecar_account_rows_view_controller.go). */
@Immutable
data class AccountRow(
    // Sdk.SidecarAccountRow* and Sdk.SidecarAccountGroup*
    val id: String,
    val groupId: String,
    val enabled: Boolean = true,
    // what it says at its end, an Sdk.SidecarAccountValue*
    val valueId: String = "",
    val count: Long = 0,
    val name: String = "",
)

/** The list, and the rows of the page behind its first row, Account. */
@Immutable
internal data class AccountRows(val list: List<AccountRow>, val page: List<AccountRow>)

internal fun accountRowsController(controller: SidecarAccountRowsViewController) =
    object : KitController<SidecarAccountRowsSnapshot, AccountRows> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarAccountRowsSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarAccountRowsSnapshot) = snapshot.version
        override fun close() = controller.close()
        override fun read(snapshot: SidecarAccountRowsSnapshot, previous: AccountRows?) = snapshot.toRows()
    }

private fun SidecarAccountRowsSnapshot.toRows() = AccountRows(
    list = sdkValues(rows.len(), rows::get, ::accountRow),
    page = sdkValues(pageRows.len(), pageRows::get, ::accountRow),
)

private fun accountRow(row: SidecarAccountRow) = AccountRow(row.id, row.groupId, row.enabled, row.valueId, row.count, row.name)

/**
 * Account's list for the person signed in, whatever state their Sidecar is
 * in: the sdk's controller over the device's Api, and the Sidecar while one
 * is open. Another sign-in gets another. Made once the shell or the beta
 * preview shows it, so the app reads nothing new before.
 */
@HiltViewModel
internal class AccountRowsViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
    access: SidecarSdkAccess,
) : ViewModel() {
    /** The list's controller, with the rows it opened with: they are there before the first read of it. */
    internal class Opened(val controller: SidecarAccountRowsViewController, val rows: AccountRows, val holder: KitHolder<*, AccountRows>)

    var opened by mutableStateOf<Opened?>(null)
        private set

    private class EarlyAccess(val preview: Boolean, val beta: Boolean)

    // null until the list first shows, which opens it as it is to be
    private val earlyAccess = MutableStateFlow<EarlyAccess?>(null)

    private val devices = callbackFlow {
        val remove = deviceManager.addDeviceChangeListener { trySend(it?.api) }
        awaitClose(remove)
    }

    init {
        viewModelScope.launch {
            earlyAccess.filterNotNull().first()
            combine(devices, access.teamSignInChanges.onStart { emit(Unit) }, access.sidecar) { api, _, sidecar -> api to sidecar }
                .conflate()
                .collect { (api, sidecar) ->
                    follow(api)
                    // off the main thread: it reads who is signed in on that Sidecar
                    opened?.controller?.let { withContext(Dispatchers.Default) { it.attachSidecar(sidecar) } }
                }
        }
    }

    private suspend fun follow(api: Api?) {
        val open = opened
        if (open != null && withContext(Dispatchers.Default) { open.controller.readsApi(api) }) return
        opened = null
        open?.holder?.close()
        if (api == null) return
        var controller: SidecarAccountRowsViewController? = null
        val rows = try {
            withContext(Dispatchers.Default) {
                val made = api.openSidecarAccountRowsViewController(Sdk.SidecarAccountAppAndroid).also { controller = it }
                earlyAccess.value?.let { made.show(it) }
                made.snapshot.toRows()
            }
        } catch (e: CancellationException) {
            controller?.close()
            throw e
        }
        controller?.let {
            // it may have changed since
            earlyAccess.value?.let { access -> it.show(access) }
            opened = Opened(it, rows, KitHolder(viewModelScope, accountRowsController(it)))
        }
    }

    /** What the app knows of early access: whether the [preview]'s bar shows, and whether Beta does. */
    fun setEarlyAccess(preview: Boolean, beta: Boolean) {
        val access = EarlyAccess(preview, beta)
        earlyAccess.value = access
        opened?.controller?.show(access)
    }

    private fun SidecarAccountRowsViewController.show(access: EarlyAccess) {
        setPreview(access.preview)
        setBeta(access.beta)
    }

    override fun onCleared() {
        opened?.holder?.close()
    }
}

/** The list now, with the controller running while it shows on a started screen. */
@Composable
internal fun AccountRowsViewModel.shown(preview: Boolean, beta: Boolean): List<AccountRow> {
    val open = opened(preview, beta) ?: return emptyList()
    return (open.holder.shown() ?: open.rows).list
}

/** The rows of the page behind Account, which hold no values: nothing runs for them. */
@Composable
internal fun AccountRowsViewModel.page(preview: Boolean, beta: Boolean): List<AccountRow> =
    opened(preview, beta)?.rows?.page.orEmpty()

@Composable
private fun AccountRowsViewModel.opened(preview: Boolean, beta: Boolean): AccountRowsViewModel.Opened? {
    LaunchedEffect(this, preview, beta) { setEarlyAccess(preview, beta) }
    return opened
}
