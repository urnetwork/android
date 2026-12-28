package com.bringyour.network.ui.account.team

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamAskSnapshot
import com.bringyour.sdk.SidecarTeamAskViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** An invited person's first device, which asks to be let into the Team (TM2, sidecar_team_ask_view_controller.go). */
@Immutable
internal data class TeamAskUi(
    // of where this device stands
    val read: PageRead,
    // Sdk.SidecarTeamAskNone, SidecarTeamAskWaits or SidecarTeamAskIn, "" until read
    val deviceId: String,
    // this device's own, twelve groups; none until it is known
    val safetyNumber: List<String> = emptyList(),
    // Sdk.SidecarTeamFieldInvalid, SidecarTeamAskPartInvite or SidecarTeamAskOtherTeam, else ""
    val inviteErrorId: String = "",
    val canAsk: Boolean = false,
    // Sdk.SidecarTeamStep*
    val stateId: String = "",
    val error: TeamRefusal? = null,
    // this device came with an auth key that lets no more devices in, so somebody has to
    val keyRefused: Boolean = false,
) {
    val letIn: Boolean get() = deviceId == Sdk.SidecarTeamAskIn

    /** It asked, whether or not the read after it is here yet. */
    val waits: Boolean get() = !letIn && (deviceId == Sdk.SidecarTeamAskWaits || stateId == Sdk.SidecarTeamStepDone)

    val sending: Boolean get() = stateId == Sdk.SidecarTeamStepSending

    /** The invitation has done its part. */
    val spent: Boolean get() = letIn || stateId == Sdk.SidecarTeamStepDone
}

internal fun teamAskController(controller: SidecarTeamAskViewController) = object : KitController<SidecarTeamAskSnapshot, TeamAskUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarTeamAskSnapshot? = controller.snapshot
    override fun version(snapshot: SidecarTeamAskSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarTeamAskSnapshot, previous: TeamAskUi?) = TeamAskUi(
        read = snapshot.read.toPage(),
        deviceId = snapshot.deviceId,
        safetyNumber = sdkValues(snapshot.safetyNumber.len(), snapshot.safetyNumber::get) { it },
        inviteErrorId = snapshot.inviteErrorId,
        canAsk = snapshot.canAsk,
        stateId = snapshot.stateId,
        error = teamRefusal(snapshot.errorId, snapshot.errorMessage),
        keyRefused = snapshot.keyRefused,
    )
}

@HiltViewModel
internal class TeamAskViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess, gate: SidecarAppGate) : ViewModel() {
    val shellOpen = gate.open
    val hostState = host.state

    // being let in gives this device a new enrollment, and the page says it was: it stays through that
    val page = sidecarPage(
        host,
        access,
        { sidecar, api -> sidecar.openTeamAskViewController(api) },
        ::teamAskController,
        enrolled = false,
        followsEnrollment = false,
    )

    /** What the person typed, pasted, opened or joined with. A secret: this page's memory has it, and no saved state. */
    var invite by mutableStateOf(TextFieldValue())
        private set

    fun type(text: TextFieldValue) {
        joinedWith = false
        invite = text
        page.controller?.setInvite(text.text)
    }

    /** Tells a controller that just opened what stands in the field. */
    fun tell() {
        if (invite.text.isNotEmpty()) page.controller?.setInvite(invite.text)
    }

    /** Fills the field with an invitation that a link brought. */
    fun take(given: String?) {
        if (given != null) type(TextFieldValue(given))
    }

    // whether the field holds the invitation the person joined with, by which the sdk asks too where this phone kept it
    private var joinedWith by mutableStateOf(false)

    /** Fills the field with the invitation the person joined with. */
    fun takeJoined(given: String?) {
        take(given)
        joinedWith = given != null
    }

    /** Whether the invitation in the field has done its part. */
    fun spent(ui: TeamAskUi?): Boolean = ui != null && (ui.spent || joinedWith && ui.waits)

    fun ask() {
        page.controller?.ask(invite.text)
    }

    /** Lets go of an invitation that was used. The controller let go of its own. */
    fun forget() {
        joinedWith = false
        invite = TextFieldValue()
    }
}
