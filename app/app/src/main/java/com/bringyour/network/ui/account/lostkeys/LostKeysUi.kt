package com.bringyour.network.ui.account.lostkeys

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.account.setup.TypedCode
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarLostKeysSnapshot
import com.bringyour.sdk.SidecarLostKeysViewController
import com.bringyour.sdk.SidecarTakeBackSnapshot
import com.bringyour.sdk.SidecarTakeBackViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** The ways back for a device that lost its keys (sidecar_lost_keys_view_controller.go). A phone's keys have no pass. */
@Immutable
internal data class LostKeysUi(
    // of what is lost here: Empty once nothing is
    val read: PageRead,
    // Sdk.SidecarLostKeys*
    val stateId: String,
    val hasCodeField: Boolean = false,
    val canUnlock: Boolean = false,
    // starting new can be taken back for a while
    val canComeBack: Boolean = false,
    // Sdk.SidecarCodeRecovery*, "" for none
    val codeErrorId: String = "",
    // the place of the word that isn't on the list, from 1; 0 for none
    val codeWordPosition: Long = 0,
    // when the next code is taken, 0 for now
    val retryAtMillis: Long = 0,
    // Sdk.SidecarLostKeysAdmitter*, "" while it isn't known
    val admitterId: String = "",
    val offline: Boolean = false,
    // whether the page has it at all: not where nobody could let the new device in
    val offersStartNew: Boolean = false,
    val canStartNew: Boolean = false,
    val codeAdmits: Boolean = false,
    val codeWaits: Boolean = false,
    val codeNeeded: Boolean = false,
    // Sdk.SidecarCodeStartOver*, "" for none
    val startErrorId: String = "",
    // another number is a try that went out: what was typed goes
    val tryCount: Long = 0,
)

internal fun lostKeysController(controller: SidecarLostKeysViewController, now: () -> Long = System::currentTimeMillis) =
    object : KitController<SidecarLostKeysSnapshot, LostKeysUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarLostKeysSnapshot? = controller.snapshot?.takeIf { it.version != version }
        override fun version(snapshot: SidecarLostKeysSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarLostKeysSnapshot, previous: LostKeysUi?) = LostKeysUi(
            read = snapshot.read.toPage(),
            stateId = snapshot.stateId,
            hasCodeField = snapshot.hasCodeField,
            canUnlock = snapshot.canUnlock,
            canComeBack = snapshot.canComeBack,
            codeErrorId = snapshot.codeErrorId,
            codeWordPosition = snapshot.codeWordPosition,
            retryAtMillis = retryAt(snapshot.retryAfterSeconds, now),
            admitterId = snapshot.admitterId,
            offline = snapshot.offline,
            offersStartNew = snapshot.offersStartNew,
            canStartNew = snapshot.canStartNew,
            codeAdmits = snapshot.codeAdmits,
            codeWaits = 0 < snapshot.codeWaitSeconds,
            codeNeeded = snapshot.codeNeeded,
            startErrorId = snapshot.startErrorId,
            tryCount = snapshot.tryCount,
        )
    }

/** The way back from having started new (sidecar_take_back_view_controller.go). */
@Immutable
internal data class TakeBackUi(
    // of what is kept here: Empty where nothing can come back
    val read: PageRead,
    // Sdk.SidecarTakeBack*
    val stateId: String,
    // since when the storage in place is used, which stays here too where staysSince is set
    val startedAtMillis: Long = 0,
    val staysSince: Boolean = false,
    // Sdk.SidecarCodeTakeBack*: what stands in the way, whatever opens the old device, "" for nothing
    val refusalId: String = "",
    val hasCodeField: Boolean = false,
    // its keys were never lost: the button alone goes back
    val needsNothing: Boolean = false,
    val canTakeBack: Boolean = false,
    val retryAtMillis: Long = 0,
    // Sdk.SidecarCodeTakeBack*, SidecarCodeRecovery* or SidecarCodeStartOver*, "" for none
    val errorId: String = "",
    val codeWordPosition: Long = 0,
    val tryCount: Long = 0,
)

internal fun takeBackController(controller: SidecarTakeBackViewController, now: () -> Long = System::currentTimeMillis) =
    object : KitController<SidecarTakeBackSnapshot, TakeBackUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarTakeBackSnapshot? = controller.snapshot?.takeIf { it.version != version }
        override fun version(snapshot: SidecarTakeBackSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarTakeBackSnapshot, previous: TakeBackUi?) = TakeBackUi(
            read = snapshot.read.toPage(),
            stateId = snapshot.stateId,
            startedAtMillis = snapshot.startedAtMillis,
            staysSince = snapshot.staysSince,
            refusalId = snapshot.refusalId,
            hasCodeField = snapshot.hasCodeField,
            needsNothing = snapshot.needsNothing,
            canTakeBack = snapshot.canTakeBack,
            retryAtMillis = retryAt(snapshot.retryAfterSeconds, now),
            errorId = snapshot.errorId,
            codeWordPosition = snapshot.codeWordPosition,
            tryCount = snapshot.tryCount,
        )
    }

private fun retryAt(seconds: Long, now: () -> Long): Long = if (seconds == 0L) 0 else now() + seconds * 1000

@HiltViewModel
internal class LostKeysViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel(), LostKeysActions {
    val hostState = host.state
    val code = TypedCode()

    // no isLoading: nothing of this page stays past its controller. Starting new gives this device a new enrollment
    val page = sidecarPage(
        host,
        access,
        // the waiting page takes the code of a device that started new
        { sidecar, api -> sidecar.openLostKeysViewController(api, true) },
        { lostKeysController(it) },
        enrolled = false,
        followsEnrollment = false,
    )

    init {
        viewModelScope.launch {
            combine(snapshotFlow { page.controller }, access.phoneOffline) { controller, offline -> controller to offline }
                .collect { (controller, offline) -> controller?.setOffline(offline) }
        }
        viewModelScope.launch {
            snapshotFlow { page.snapshot?.tryCount ?: 0 }.distinctUntilChanged().drop(1).collect { code.clear() }
        }
    }

    override fun open() = code.hand { page.controller?.unlock(it) }

    override fun startNew() {
        page.controller?.startNew()
    }

    override fun refresh() {
        page.controller?.refresh()
    }

    override fun onCleared() = code.clear()
}

@HiltViewModel
internal class TakeBackViewModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
    saved: SavedStateHandle,
) : ViewModel(), TakeBackActions {
    val hostState = host.state
    val code = TypedCode()

    // the kept device whose row led here (Route.TakeBack), "" for whichever the code opens
    private val sidecarId = saved.get<String>("sidecarId").orEmpty()

    val page = sidecarPage(
        host,
        access,
        { sidecar, api -> sidecar.openTakeBackViewController(api).apply { choose(sidecarId) } },
        { takeBackController(it) },
        enrolled = false,
        followsEnrollment = false,
    )

    init {
        viewModelScope.launch {
            snapshotFlow { page.snapshot?.tryCount ?: 0 }.distinctUntilChanged().drop(1).collect { code.clear() }
        }
    }

    override fun takeBack() = code.hand { page.controller?.takeBackWithCode(it) }

    override fun takeBackAsIs() {
        page.controller?.takeBack()
    }

    override fun refresh() {
        page.controller?.refresh()
    }

    override fun onCleared() = code.clear()
}
