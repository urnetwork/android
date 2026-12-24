package com.bringyour.network.ui.account.team

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import com.bringyour.network.DeviceManager
import com.bringyour.network.MainApplication
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitHolder
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.wallet.PayoutKeyDeletion
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarTeamDeletedListener
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Where a person is in Team. Each but the first opens over the one it was opened from. */
internal enum class TeamPlace { Overview, Networks, People, Person, Waiting, Add, AuthKeys, OauthClients, SignIn, Domains, Domain, DomainMail, Audit, Webhooks }

/**
 * Team (TM1 to TM11): the pages' sdk controllers, each opened with its page,
 * and where the person is. What a role may do, every read and every change
 * are the controllers' (sdk, sidecar_team_*_view_controller.go).
 */
@HiltViewModel
internal class TeamViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val deviceManager: DeviceManager,
    gate: SidecarAppGate,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val shellOpen = gate.open
    val hostState = host.state

    val overview = page({ sidecar, api -> sidecar.openTeamViewController(api) }, ::teamController) { it.read }
    val people by lazy { page({ sidecar, api -> sidecar.openTeamPeopleViewController(api) }, ::teamPeopleController) { it.read } }
    val waiting by lazy { page({ sidecar, api -> sidecar.openTeamWaitingViewController(api) }, ::teamWaitingController) { it.read } }

    val domains by lazy { page({ sidecar, api -> sidecar.openTeamDomainsViewController(api) }, ::teamDomainsController) { it.read } }

    // these can hold a made key, a client's secret, a sync token or a webhook's: nothing of them is kept over a background.
    // The ways in, the auth keys and the OAuth clients are one controller's
    val add by lazy { page({ sidecar, api -> sidecar.openTeamAddViewController(api) }, ::teamAddController) }
    val signIn by lazy { page({ sidecar, api -> sidecar.openTeamSignInViewController(api) }, ::teamSignInController) }
    val audit by lazy { page({ sidecar, api -> sidecar.openTeamAuditViewController(api) }, ::teamAuditController) }

    // a Team is its server's: these pages work before this device is enrolled
    private fun <C : Any, S : Any> page(open: (Sidecar, Api) -> C?, adapt: (C) -> KitController<*, S>, readOf: ((S) -> PageRead)? = null) =
        sidecarPage(host, access, open, adapt, enrolled = false, isLoading = readOf?.let { read -> { shown -> read(shown).isLoading } })

    /** The places under the one shown, which is the last. */
    var places by mutableStateOf(listOf(TeamPlace.Overview))
        private set

    // the controller that holds the person whose page is open
    private var personHolder: KitHolder<*, *>? = null

    fun openPerson(memberId: String) {
        people.controller?.openPerson(memberId) ?: return
        personHolder = people.holder
        open(TeamPlace.Person)
    }

    /** The domain whose page is open. */
    var domain by mutableStateOf("")
        private set

    fun openDomain(name: String) {
        domain = name
        open(TeamPlace.Domain)
    }

    /** Leaves the page of a domain that is the network's no more, and its mail's once this person may no longer change it. */
    fun domainLeft(place: TeamPlace) {
        if (place in places) places = places.takeWhile { it != place }
    }

    /** Leaves the page of a person whom the controller that opened after a background doesn't hold. */
    fun peopleOpened() {
        if (places.last() == TeamPlace.Person && people.holder != null && people.holder !== personHolder) places = places.dropLast(1)
    }

    /** Opens [place] over the one shown. */
    fun open(place: TeamPlace) {
        places = places.takeWhile { it != place } + place
    }

    /** Opens [place] from the Team page, in place of what stands beside it. */
    fun openFromTeam(place: TeamPlace) {
        leave(places.last())
        places = listOf(TeamPlace.Overview, place)
    }

    /** Whether there was a place to go back to. */
    fun back(): Boolean {
        if (places.size == 1) return false
        leave(places.last())
        places = places.dropLast(1)
        return true
    }

    /** Signs this device in to the network that the person chose, with the sign-in the sdk gave for it. */
    val entry = NetworkEntry(context, deviceManager)

    private fun leave(place: TeamPlace) {
        if (place == TeamPlace.Person) people.controller?.closePerson()
    }

    /**
     * Sends the deletion the person confirmed. The Team's end also ends the
     * sign-in on this device, whether or not this page still shows, but never
     * another sign-in made since.
     */
    fun confirmDeletion(deletion: TeamDeletionUi, keyReview: PayoutKeyDeletion?) {
        val application = context as? MainApplication ?: return
        val device = deviceManager.device ?: return
        val generation = deviceManager.deviceGeneration
        val signIn = deviceManager.jwtFlow.value
        val devices = deviceManager
        val main = ContextCompat.getMainExecutor(context)
        overview.controller?.confirmDeletion(
            deletion.id,
            SidecarTeamDeletedListener { networkId ->
                main.execute {
                    if (devices.device === device && devices.deviceGeneration == generation && devices.jwtFlow.value === signIn) {
                        application.deletedTeam(device, networkId, keyReview)
                    }
                }
            },
        )
    }
}

/** The page that approves the person's own new device ([DeviceApprovalScreen]): the waiting list's controller, for that one device. */
@HiltViewModel
internal class DeviceApprovalViewModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
    gate: SidecarAppGate,
) : ViewModel() {
    val shellOpen = gate.open
    val hostState = host.state

    // nothing stays over a background: the number is compared anew
    val waiting = sidecarPage(host, access, { sidecar, api -> sidecar.openTeamWaitingViewController(api) }, ::teamWaitingController, enrolled = false)
}

/** The way from the network this device is signed in to into another of the person's. Main thread. */
@Stable
internal class NetworkEntry(private val context: Context, private val deviceManager: DeviceManager) {
    // the sign-in that the person went no further with, once they heard what the switch would lose here
    private var declined by mutableStateOf("")

    /**
     * Leaves the network for the one of [byJwt], as a switch of accounts does. Never one that was asked for under
     * another sign-in: the controller that gave it ends with that one.
     */
    fun enter(byJwt: String) {
        val application = context.applicationContext as? MainApplication ?: return
        application.switchNetwork(deviceManager.device ?: return, byJwt) { declined = byJwt }
    }

    /** [switch] as the page shows and follows it: over, once the person stayed. */
    fun of(switch: TeamSwitchUi?): TeamSwitchUi? = switch?.takeIf { it.byJwt.isEmpty() || it.byJwt != declined }

    /** Takes up the sign-in where the person stayed before. False for none. */
    fun again(): Boolean = declined.isNotEmpty().also { declined = "" }
}
