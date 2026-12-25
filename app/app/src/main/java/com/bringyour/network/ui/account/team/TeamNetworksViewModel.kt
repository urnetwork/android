package com.bringyour.network.ui.account.team

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.sdk.Sidecar
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the person's networks show. Account's card asks for none of them. */
internal enum class TeamNetworksPage(@StringRes val title: Int) {
    Card(R.string.account_team),
    Join(R.string.team_join),
    Networks(R.string.team_network_switch),
}

/** The current route and its resumed lifecycle are checked on the main thread. */
internal class TeamNetworksDestination(val page: TeamNetworksPage, val current: () -> Boolean)

/** Binds the visible page to the Sidecar and the sign-in the app holds, and lets go as either changes. */
@HiltViewModel
internal class TeamNetworksViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val deviceManager: DeviceManager,
    gate: SidecarAppGate,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val shellOpen = gate.open

    private val visible = MutableStateFlow<TeamNetworksDestination?>(null)
    private val model = TeamNetworksModel()
    private var bound by mutableStateOf<TeamNetworksController?>(null)
    private var sidecar: Sidecar? = null
    private var job: Job? = null
    private var waiting by mutableStateOf<String?>(null)

    /** A signed-in Sidecar answers the page. */
    val ready: Boolean get() = bound?.current == true
    val ui: TeamNetworksUi get() = model.ui

    /** This device's safety number while its Team has not let it in, "" for one that cannot be shown. */
    val deviceWaiting: String? get() = waiting.takeIf { ready }

    init {
        viewModelScope.launch {
            combine(visible, access.sidecar, access.teamSignInChanges) { _, _, _ -> Unit }.collect { bind() }
        }
        viewModelScope.launch {
            // whatever the core tells of may be the approval this device waits for
            host.events.collect { if (waiting != null) readDeviceWaiting() }
        }
    }

    fun show(destination: TeamNetworksDestination) {
        if (shellOpen.value && destination.current()) visible.value = destination
    }

    fun hide(destination: TeamNetworksDestination) {
        if (visible.value !== destination) return
        visible.value = null
        release()
    }

    fun reload() = act(TeamNetworksPage.Networks) { load() }

    fun join(invite: String) = act(TeamNetworksPage.Join) { join(invite) }

    fun open(networkId: String) = act(TeamNetworksPage.Join, TeamNetworksPage.Networks) { open(networkId) }

    /** One of the page's calls at a time. */
    private fun act(vararg pages: TeamNetworksPage, ask: suspend TeamNetworksModel.() -> Unit) {
        if (!ready || visible.value?.page !in pages || job?.isActive == true) return
        job = viewModelScope.launch { model.ask() }
    }

    private fun bind() {
        // the same sign-in on the same page: what the person joined or typed stays
        if (ready) return
        release()
        val destination = visible.value ?: return
        if (!shellOpen.value || !destination.current()) return
        val sidecar = access.sidecar.value ?: return
        val device = deviceManager.device ?: return
        val application = context as? MainApplication ?: return
        val signIn = access.teamSignIn(sidecar) ?: return
        val api = runCatching { signIn.api() }.getOrNull() ?: return
        val networkId = access.teamNetworkId(sidecar) ?: return
        val controller = SdkTeamNetworks(sidecar, api, device, application, networkId) {
            visible.value === destination && shellOpen.value && destination.current() &&
                access.sidecar.value === sidecar && deviceManager.device === device && signIn.current &&
                runCatching { api.hasNetworkCredential() && !api.hasAccountSignInNotice() }.getOrDefault(false)
        }
        if (!controller.current) return
        this.sidecar = sidecar
        bound = controller
        model.bind(controller)
        when (destination.page) {
            TeamNetworksPage.Card -> readDeviceWaiting()
            TeamNetworksPage.Networks -> reload()
            TeamNetworksPage.Join -> Unit
        }
    }

    /** Whether this device waits for its Team, asked of the core it was opened with. */
    private fun readDeviceWaiting() {
        val controller = bound ?: return
        val sidecar = sidecar ?: return
        viewModelScope.launch {
            val read = withContext(Dispatchers.IO) {
                runCatching {
                    decodeTeamDeviceWaiting(sidecar.team().deviceAdmission(), TeamSafetyNumberSettings.default())
                }.getOrNull()
            }
            if (bound === controller) waiting = read
        }
    }

    private fun release() {
        job?.cancel()
        job = null
        model.clear()
        waiting = null
        bound = null
        sidecar = null
    }

    override fun onCleared() {
        visible.value = null
        release()
    }
}
