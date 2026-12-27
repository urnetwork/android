package com.bringyour.network.ui.account.setup

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarWaitingSnapshot
import com.bringyour.sdk.SidecarWaitingViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** A device that isn't in its network yet (sidecar_waiting_view_controller.go). */
@Immutable
internal data class WaitingUi(
    // Sdk.SidecarWaitingReading and its siblings
    val stateId: String,
    // Sdk.SidecarWaitingBy*, "" while that isn't known
    val byId: String = "",
    // Sdk.SidecarWaitingCode*, "" while no code was entered
    val codeId: String = "",
    // Sdk.SidecarWaitingError*, "" for none
    val errorId: String = "",
    // the place of the first word that isn't on the list, 0 for none
    val wordPosition: Int = 0,
    val offline: Boolean = false,
    // three lines, "" while there is none to compare
    val safetyNumber: String = "",
    val urCommand: String = "",
    // this device started new, and the old one can still come back
    val hasOldDevice: Boolean = false,
    val canEnterCode: Boolean = false,
    // the network can be asked once more, and is being asked
    val canLookAgain: Boolean = false,
    val looking: Boolean = false,
    // how long after its entry the code counts, 0 for at once
    val codeWaitHours: Int = 0,
    val codeNeedsAdmin: Boolean = false,
    val codeAtMillis: Long = 0,
    val codeUntilMillis: Long = 0,
    // grows when an entry was used up
    val codesUsed: Int = 0,
    // this device came with an auth key that lets no more devices in, so somebody has to
    val keyRefused: Boolean = false,
) {
    /** The code is what this page is for now, so its field is open without a press. */
    val asksForCode: Boolean
        get() = canEnterCode && (byId == Sdk.SidecarWaitingByCode || codeId == Sdk.SidecarWaitingCodeAgain || codeId == Sdk.SidecarWaitingCodeEnded ||
            codeId == Sdk.SidecarWaitingCodeExpired)
}

internal fun waitingController(controller: SidecarWaitingViewController) = object : KitController<SidecarWaitingSnapshot, WaitingUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarWaitingSnapshot? = controller.snapshot?.takeIf { it.version != version }
    override fun version(snapshot: SidecarWaitingSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarWaitingSnapshot, previous: WaitingUi?) = WaitingUi(
        stateId = snapshot.stateId,
        byId = snapshot.byId,
        codeId = snapshot.codeId,
        errorId = snapshot.errorId,
        wordPosition = snapshot.codeWordPosition.toInt(),
        offline = snapshot.offline,
        safetyNumber = snapshot.safetyNumber,
        urCommand = snapshot.urCommand,
        hasOldDevice = snapshot.hasOldDevice,
        canEnterCode = snapshot.canEnterCode,
        canLookAgain = snapshot.canLookAgain,
        looking = snapshot.looking,
        codeWaitHours = snapshot.codeWaitHours.toInt(),
        codeNeedsAdmin = snapshot.codeNeedsAdmin,
        codeAtMillis = snapshot.codeAtMillis,
        codeUntilMillis = snapshot.codeUntilMillis,
        codesUsed = snapshot.codesUsed.toInt(),
        keyRefused = snapshot.keyRefused,
    )
}

/** What the person types of their recovery code. A secret: this page's memory has it, and no saved state or print of one. */
@Stable
internal class TypedCode {
    var text by mutableStateOf("")

    /** Another number is another field, with nothing in it. */
    var field by mutableIntStateOf(0)
        private set

    fun clear() {
        text = ""
        field += 1
    }

    /** Hands use the words as bytes, which are wiped after it. */
    fun hand(use: (ByteArray) -> Unit) {
        val words = text.encodeToByteArray()
        try {
            use(words)
        } finally {
            words.fill(0)
        }
    }

    override fun toString() = "TypedCode"
}

@HiltViewModel
internal class WaitingViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel(), WaitingActions {
    val hostState = host.state
    val code = TypedCode()

    // no isLoading: nothing of this page stays past its controller. Being let in gives this device a new enrollment
    val page = sidecarPage(
        host,
        access,
        { sidecar, api -> sidecar.openWaitingViewController(api) },
        ::waitingController,
        enrolled = false,
        followsEnrollment = false,
    )

    init {
        viewModelScope.launch {
            combine(snapshotFlow { page.controller }, access.phoneOffline) { controller, offline -> controller to offline }
                .collect { (controller, offline) -> controller?.setOffline(offline) }
        }
        viewModelScope.launch {
            snapshotFlow { page.snapshot?.codesUsed ?: 0 }.distinctUntilChanged().drop(1).collect { code.clear() }
        }
    }

    override fun enterCode() = code.hand { page.controller?.enterCode(it) }

    override fun lookAgain() {
        page.controller?.lookAgain()
    }

    override fun onCleared() = code.clear()
}
