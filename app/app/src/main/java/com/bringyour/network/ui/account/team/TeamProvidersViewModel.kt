package com.bringyour.network.ui.account.team

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarTeam
import com.bringyour.sdk.SidecarTeamListener
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Binds the open Identity provider page to the Sidecar and the sign-in the app holds. */
@HiltViewModel
internal class TeamProvidersViewModel @Inject constructor(
    private val access: SidecarSdkAccess,
    private val deviceManager: DeviceManager,
) : ViewModel() {
    // the page's own proof that it is open and its reader an admin
    private val visible = MutableStateFlow<(() -> Boolean)?>(null)
    private val model = TeamProvidersModel()
    private var bound: TeamProvidersController? = null
    private var changes: Sub? = null
    private var job: Job? = null

    val ui: TeamProvidersUi get() = model.ui

    init {
        viewModelScope.launch {
            combine(visible, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collect { bind() }
        }
    }

    fun show(page: () -> Boolean) {
        visible.value = page
    }

    fun hide(page: () -> Boolean) {
        if (visible.value !== page) return
        visible.value = null
        release()
    }

    fun reload() {
        val source = bound ?: return
        source.refresh()
        viewModelScope.launch { model.load() }
    }

    fun open(provider: TeamProvider) = act { open(provider) }

    fun confirm(prompt: TeamProviderPrompt) = act { confirm(prompt) }

    fun cancel() = model.cancel()

    /** One plan or removal at a time. */
    private fun act(ask: suspend TeamProvidersModel.() -> Unit) {
        if (bound?.current != true || job?.isActive == true) return
        job = viewModelScope.launch { model.ask() }
    }

    private fun bind() {
        if (bound?.current == true) return
        release()
        val page = visible.value ?: return
        val sidecar = access.sidecar.value ?: return
        val device = deviceManager.device ?: return
        val signIn = access.teamSignIn(sidecar) ?: return
        val api = runCatching { signIn.api() }.getOrNull() ?: return
        val networkId = access.teamNetworkId(sidecar) ?: return
        val controller = SdkTeamProviders(sidecar, api, networkId, access) {
            visible.value === page && page() && access.sidecar.value === sidecar && deviceManager.device === device && signIn.current
        }
        if (!controller.current) return
        bound = controller
        model.bind(controller)
        // the sdk tells of a change on a thread of its own
        changes = sidecar.team().addListener(object : SidecarTeamListener {
            override fun onTeamChanged() {
                viewModelScope.launch { if (bound === controller) model.load() }
            }
        })
        reload()
    }

    private fun release() {
        changes?.close()
        changes = null
        job?.cancel()
        job = null
        bound = null
        model.clear()
    }

    override fun onCleared() {
        visible.value = null
        release()
    }
}

/** One sign-in's calls. Each carries [api]'s network sign-in, the person's own. */
private class SdkTeamProviders(
    private val sidecar: Sidecar,
    private val api: Api,
    private val networkId: String,
    private val access: SidecarSdkAccess,
    private val stillCurrent: () -> Boolean,
) : TeamProvidersController {
    override val current: Boolean get() = stillCurrent()

    override suspend fun owner(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val enrollment = access.memberEnrollment(sidecar)
            enrollment != null && enrollment.verifiedForRead() &&
                sidecar.team().isOwnerForMemberWithApi(api, networkId, enrollment.expectedMemberId) && enrollment.current
        }.getOrDefault(false)
    }

    override suspend fun state(): String = call { it.state() }

    override suspend fun plan(requestJson: String): String = call { it.planRemoveIdp(requestJson) }

    override suspend fun remove(requestJson: String): String = call { it.removeIdp(requestJson) }

    /** The Api set anew makes the sdk read the state too. */
    override fun refresh() {
        if (stillCurrent()) sidecar.team().setApi(api)
    }

    private suspend fun call(ask: (SidecarTeam) -> String): String {
        check(stillCurrent()) { "the sign-in changed" }
        return withContext(Dispatchers.IO) { ask(sidecar.team()) }
    }
}
