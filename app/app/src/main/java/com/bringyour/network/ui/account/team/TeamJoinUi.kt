package com.bringyour.network.ui.account.team

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.apiPage
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamJoinSnapshot
import com.bringyour.sdk.SidecarTeamJoinViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.launch

/** Joining a Team with an invitation (TM2, sidecar_team_join_view_controller.go). */
@Immutable
internal data class TeamJoinUi(
    // of the sign-in that would join
    val read: PageRead,
    val addresses: List<String>,
    val networkName: String,
    // Sdk.SidecarTeamJoinNoAddress, or "" for a sign-in that can join
    val signInReasonId: String,
    val inviteErrorId: String,
    val canJoin: Boolean,
    // Sdk.SidecarTeamStep*
    val stateId: String,
    val error: TeamRefusal?,
    // what the invitation gave, "" where the server said none
    val roleId: String,
    // every seat was taken: the person is in once one is free
    val waitingForSeat: Boolean,
    // the person was in it before, and this phone couldn't keep the invitation
    val wasMember: Boolean = false,
    val notKept: Boolean = false,
    // going to the Team, null until it is asked for
    val opening: TeamSwitchUi?,
    // what the invitation is for, null without a whole one
    val invitation: TeamInvitationUi? = null,
) {
    val joined: Boolean get() = stateId == Sdk.SidecarTeamStepDone
}

internal fun teamJoinController(controller: SidecarTeamJoinViewController) = object : KitController<SidecarTeamJoinSnapshot, TeamJoinUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarTeamJoinSnapshot? = controller.snapshot
    override fun version(snapshot: SidecarTeamJoinSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarTeamJoinSnapshot, previous: TeamJoinUi?) = TeamJoinUi(
        read = snapshot.read.toPage(),
        addresses = sdkValues(snapshot.addresses.len(), snapshot.addresses::get) { it },
        networkName = snapshot.networkName,
        signInReasonId = snapshot.signInReasonId,
        inviteErrorId = snapshot.inviteErrorId,
        canJoin = snapshot.canJoin,
        stateId = snapshot.stateId,
        error = teamRefusal(snapshot.errorId, snapshot.errorMessage),
        roleId = snapshot.roleId,
        waitingForSeat = snapshot.waitingForSeat,
        wasMember = snapshot.wasMember,
        notKept = snapshot.notKept,
        invitation = snapshot.invitation?.let(::teamInvitation),
        opening = snapshot.opening?.let { TeamSwitchUi("", it.stateId, it.byJwt, teamRefusal(it.errorId, it.errorMessage)) },
    )
}

@HiltViewModel
internal class TeamJoinViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
    private val access: SidecarSdkAccess,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val page = apiPage(deviceManager, { api -> access.openTeamJoin(api) ?: api.openSidecarTeamJoinViewController() }, ::teamJoinController)

    /** What the person typed, pasted or opened. A secret: this page's memory has it, and no saved state. */
    var invite by mutableStateOf(TextFieldValue())
        private set

    fun type(text: TextFieldValue) {
        invite = text
        page.controller?.setInvite(text.text)
    }

    /** Tells a controller that just opened what stands in the field. */
    fun tell() {
        if (invite.text.isNotEmpty()) page.controller?.setInvite(invite.text)
    }

    /** Fills the field with the invitation a link brought. */
    fun takeLink() {
        TeamInviteLinks.take()?.let { type(TextFieldValue(it)) }
    }

    fun join() {
        page.controller?.join(invite.text)
    }

    // the invitation that was used, for this device to ask with once it is in the Team. As secret as the field
    private var joinedWith = ""

    /** Lets go of an invitation that was used, but for the way into its Team. */
    fun used() {
        if (invite.text.isEmpty()) return
        joinedWith = invite.text
        invite = TextFieldValue()
    }

    /** The person stays in this network: the switch would sign them out of an account whose recovery phrase nobody saved. */
    var phraseUnsaved by mutableStateOf(false)
        private set

    fun enter(byJwt: String) {
        viewModelScope.launch {
            phraseUnsaved = !enterNetwork(context, deviceManager, byJwt, joinedWith) { page.controller?.stayHere() }
        }
    }

    override fun onCleared() {
        joinedWith = ""
    }
}
