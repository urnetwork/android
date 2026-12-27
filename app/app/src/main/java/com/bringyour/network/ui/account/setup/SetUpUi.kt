package com.bringyour.network.ui.account.setup

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.account.storage.leftStorageController
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.limits.LimitUi
import com.bringyour.network.ui.limits.toUi
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarSetUpSnapshot
import com.bringyour.sdk.SidecarSetUpViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** The first run of Burner, Bot and Storage: this device starts the network (sidecar_set_up_view_controller.go). */
@Immutable
internal data class SetUpUi(
    // Sdk.SidecarSetUp*
    val stateId: String,
    // Sdk.SidecarSetUpCode*, "" before the end
    val codeId: String = "",
    // when the code that the page opened on was made, 0 where that isn't known
    val codeMadeMs: Long = 0,
    // Sdk.SidecarSetUpError*, "" for none
    val errorId: String = "",
    // the limit of the network that stopped it, null for none
    val limit: LimitUi? = null,
    val offline: Boolean = false,
    // while the page shows them
    val words: SetUpWords? = null,
    // this device is set up already, and the page is its code's
    val codeOnly: Boolean = false,
    // an older code counts until the one shown here does
    val replaces: Boolean = false,
    val canCreateCode: Boolean = false,
    // the free plan: the network's store is this device's own, which nothing brings back
    val ownStore: Boolean = false,
    // the device that was first, "" while the server hasn't said its name
    val starterName: String = "",
) {
    /** The page has done its part, so the way out of it says so. */
    val ended: Boolean get() = stateId == Sdk.SidecarSetUpDone || stateId == Sdk.SidecarSetUpOtherFirst
}

/** The 12 words of a recovery code. A secret: this page's memory has them, and nothing that prints a state. */
@Immutable
internal class SetUpWords(val list: List<String>) {
    override fun equals(other: Any?) = other is SetUpWords && other.list == list
    override fun hashCode() = 0
    override fun toString() = "SetUpWords"
}

internal fun setUpController(controller: SidecarSetUpViewController) = object : KitController<SidecarSetUpSnapshot, SetUpUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarSetUpSnapshot? = controller.snapshot?.takeIf { it.version != version }
    override fun version(snapshot: SidecarSetUpSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarSetUpSnapshot, previous: SetUpUi?) = SetUpUi(
        stateId = snapshot.stateId,
        codeId = snapshot.codeId,
        codeMadeMs = snapshot.codeMadeMs,
        errorId = snapshot.errorId,
        limit = snapshot.limit?.toUi(),
        offline = snapshot.offline,
        // none where they went since the snapshot
        words = controller.words().takeIf { snapshot.hasWords && 0 < it.len() }?.let { SetUpWords(sdkValues(it.len(), it::get) { word -> word }) },
        codeOnly = snapshot.codeOnly,
        replaces = snapshot.replaces,
        canCreateCode = snapshot.canCreateCode,
        ownStore = snapshot.ownStore,
        starterName = snapshot.starterName,
    )
}

/** [page]'s actions, of which the ones that set up wait until the device confirmed that the person is there. */
internal class ConfirmedSetUp(
    private val page: SetUpActions,
    private val scope: CoroutineScope,
    // "Set up" shows words first, except on the free plan
    private val setUpActs: () -> Boolean,
    private val confirm: suspend () -> Boolean,
) : SetUpActions by page {
    private var asking: Job? = null

    override fun setUp() = if (setUpActs()) ask(page::setUp) else page.setUp()

    override fun wroteDown() = ask(page::wroteDown)

    override fun later() = ask(page::later)

    private fun ask(act: () -> Unit) {
        if (asking?.isActive == true) return
        asking = scope.launch { if (confirm()) act() else page.notConfirmed() }
    }
}

@HiltViewModel
internal class SetUpViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel(), SetUpActions {
    val hostState = host.state

    // no isLoading: nothing of this page stays past its controller. The set-up gives this device two new enrollments
    val page = sidecarPage(
        host,
        access,
        { sidecar, api -> sidecar.openSetUpViewController(api) },
        ::setUpController,
        enrolled = false,
        followsEnrollment = false,
    )

    // an export can take the place of the set-up while nothing is stored here
    val restore = sidecarPage(
        host,
        access,
        { sidecar, api -> sidecar.openStorageRestoreViewController(api) },
        ::restoreController,
        enrolled = false,
        followsEnrollment = false,
    )

    // what an earlier sign-out left on this phone
    val left = sidecarPage(host, access, { sidecar, _ -> sidecar.openKeptStorageViewController() }, ::leftStorageController, enrolled = false)

    init {
        viewModelScope.launch {
            combine(snapshotFlow { page.controller }, access.phoneOffline) { controller, offline -> controller to offline }
                .collect { (controller, offline) -> controller?.setOffline(offline) }
        }
    }

    override fun setUp() {
        page.controller?.setUp()
    }

    override fun wroteDown() {
        page.controller?.wroteDown()
    }

    override fun later() {
        page.controller?.later()
    }

    override fun deleteLeft(key: String) {
        left.controller?.delete(key)
    }

    override fun notConfirmed() {
        page.controller?.notConfirmed()
    }

    override fun createCode() {
        page.controller?.createCode()
    }
}
