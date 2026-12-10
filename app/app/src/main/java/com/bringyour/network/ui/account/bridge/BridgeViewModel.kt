package com.bringyour.network.ui.account.bridge

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.SidecarSignInBinding
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.Api
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.Sidecar
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class BridgeViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
    private val devices: DeviceManager,
) : ViewModel() {
    internal val model = BridgeScreenModel(host.state.value, ::inactiveHost)

    private var visible = false
    private var owner: BridgeOwner? = null
    private var session: BridgeReadSession? = null
    private var reader: Job? = null

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collect { bind() }
        }
    }

    internal fun show() {
        if (visible) return
        visible = true
        bind()
    }

    internal fun hide() {
        visible = false
        bind()
    }

    internal fun reload() {
        if (!visible) return
        val active = session
        if (active == null || !active.canContinue()) {
            bind()
        } else {
            active.requests.trySend(Unit)
        }
    }

    private fun bind() {
        val previousOwner = owner
        if (previousOwner != null && !previousOwner.current()) {
            retire()
            owner = null
            model.hide(inactiveHost(), ownerChanged = true)
        }
        val hostState = host.state.value
        if (!visible || !sidecarSurfaceRuns(hostState)) {
            retire()
            model.hide(BridgeState.Host(hostState))
            return
        }
        val previousSession = session
        if (previousSession?.canContinue() == true) return
        if (previousSession != null) model.hide(inactiveHost(), ownerChanged = true)
        retire()
        val currentOwner = owner ?: openOwner()
        if (currentOwner == null) {
            model.hide(inactiveHost())
            return
        }
        owner = currentOwner
        val next = BridgeReadSession(currentOwner) { sidecarSurfaceRuns(host.state.value) }
        session = next
        model.begin(next)
        reader = viewModelScope.launch { readWhileVisible(next) }
    }

    private fun openOwner(): BridgeOwner? {
        val sidecar = access.sidecar.value ?: return null
        val device = devices.device ?: return null
        val signIn = access.teamSignIn(sidecar) ?: return null
        val networkId = access.teamNetworkId(sidecar) ?: return null
        return BridgeOwner(sidecar, device, signIn, networkId) {
            access.sidecar.value === sidecar && devices.device === device
        }.takeIf { it.current() }
    }

    private fun retire() {
        session?.retire()
        reader?.cancel()
        session = null
        reader = null
    }

    private suspend fun readWhileVisible(current: BridgeReadSession) {
        try {
            val admitted = withContext(Dispatchers.IO) {
                val enrollment = access.memberEnrollment(current.owner.sidecar)
                enrollment != null && current.admit(enrollment)
            }
            if (!admitted) {
                model.unavailable(current)
                return
            }
            for (ignored in current.requests) {
                val snapshot = withContext(Dispatchers.IO) {
                    try {
                        current.read()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                }
                if (!model.publish(current, snapshot)) break
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            model.publish(current, null)
        } finally {
            current.retire()
            if (session === current) {
                session = null
                reader = null
            }
        }
    }

    private fun inactiveHost(): BridgeState.Host {
        val current = host.state.value
        if (!sidecarSurfaceRuns(current)) return BridgeState.Host(current)
        val sidecar = access.sidecar.value
        if (sidecar != null && access.teamSignIn(sidecar)?.current != true) {
            return BridgeState.Host(SidecarHostState.NotSignedIn)
        }
        return BridgeState.Host(SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_UNKNOWN_STATE), retryable = true)
    }

    override fun onCleared() {
        hide()
    }
}

private class BridgeOwner(
    val sidecar: Sidecar,
    private val device: DeviceLocal,
    private val signIn: SidecarSignInBinding<Api>,
    private val networkId: String,
    private val stillOpen: () -> Boolean,
) {
    fun current(): Boolean = stillOpen() && signIn.current

    fun readNetwork(): BridgeNetwork? = runCatching {
        val snapshot = device.networkSpace?.asyncLocalState?.localState?.authStateSnapshot ?: return null
        if (snapshot.accountSignInRequired) return null
        val credential = snapshot.parseByJwt() ?: return null
        if (credential.networkId?.idStr != networkId) return null
        val status = device.bridgeStatus
        val roles = status?.networks
        val primaryMatches = roles != null && (0L until roles.len()).any { index ->
            val role = roles[index]
            role?.hosting == true && role.networkId?.idStr == networkId
        }
        val block = if (primaryMatches) status?.block.orEmpty() else ""
        BridgeNetwork(credential.networkName.orEmpty(), block)
    }.getOrNull()
}

/** Coalesces requests from the visible screen over the host's Sidecar. */
private class BridgeReadSession(val owner: BridgeOwner, private val hostRuns: () -> Boolean) : BridgeScope {
    val requests = Channel<Unit>(Channel.CONFLATED).also { it.trySend(Unit) }

    @Volatile private var retired = false
    @Volatile private var enrollment: SidecarMemberEnrollment? = null

    private fun ownerCurrent(): Boolean = !retired && hostRuns() && owner.current()

    fun canContinue(): Boolean = ownerCurrent() && enrollment?.observationCurrent != false

    override fun current(): Boolean = ownerCurrent() && enrollment?.observationCurrent == true && ownerCurrent()

    private fun verified(): Boolean {
        if (current() && enrollment?.verifiedForRead() == true && current()) return true
        retire()
        return false
    }

    fun admit(enrollment: SidecarMemberEnrollment): Boolean {
        this.enrollment = enrollment
        return verified()
    }

    fun read(): BridgeOverview? {
        if (!verified()) return null
        val overview = try {
            // The SDK's listener registration records a publishing prompt before delivering it.
            val json = owner.sidecar.listeners().list("""{"include_own_view":false}""")
            if (!ownerCurrent()) return null
            val devices = decodeBridgeDevices(json)
            BridgeOverview(owner.readNetwork(), devices)
        } finally {
            verified()
        }
        return overview.takeUnless { retired }
    }

    fun retire() {
        retired = true
        requests.close()
    }
}
