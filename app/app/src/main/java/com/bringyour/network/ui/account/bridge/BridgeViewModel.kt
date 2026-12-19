package com.bringyour.network.ui.account.bridge

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.DeviceManager
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.SidecarSignInBinding
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.network.ui.account.connected.ConnectedAppsSession
import com.bringyour.sdk.SidecarTlsSignInListener
import com.bringyour.sdk.Api
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarListenersListener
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

    internal val publishing = BridgePublishing(viewModelScope, Dispatchers.IO) { session?.requests?.trySend(Unit) }
    private var locale = ""

    private var endpointJob: Job? = null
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

    internal fun show(languageTag: String) {
        if (visible && locale == languageTag) return
        if (visible) hide()
        locale = languageTag
        visible = true
        bind()
    }

    internal fun hide() {
        visible = false
        bind()
    }

    internal fun reload() {
        if (!visible) return
        if (publishing.state == BridgePublishingState.Live) {
            publishing.refresh()
            return
        }
        val active = session
        if (active == null || !active.canContinue()) {
            bind()
        } else {
            active.requests.trySend(Unit)
        }
    }

    internal fun useEndpoint(target: BridgeTarget, action: BridgeEndpointAction, use: (String) -> Unit) {
        val active = session ?: return
        val expected = model.endpoint(active, target, action) ?: return
        val place = model.place
        endpointJob?.cancel()
        endpointJob = viewModelScope.launch {
            val fresh = withContext(Dispatchers.IO) {
                runCatching { active.read()?.endpoint(target, action) }.getOrNull()
            }
            if (fresh == expected && visible && session === active && model.place == place &&
                model.endpoint(active, target, action) == expected
            ) use(expected)
        }
    }

    internal var signInPage by mutableStateOf<BridgeSignInPage?>(null)
        private set

    internal fun signIn(target: BridgeTarget) {
        val current = session ?: return
        if (!visible || signInPage != null || !model.offersSignIn(current, target)) return
        signInPage = BridgeSignInPage(target, current, viewModelScope).also { it.observe() }
    }

    internal fun closeName() {
        signInPage?.close()
        signInPage = null
    }

    internal var localPage by mutableStateOf<BridgeLocalPage?>(null)
        private set

    internal fun navigate(place: BridgePlace) {
        retirePage()
        model.navigate(place)
        val active = session ?: return
        val device = (model.state as? BridgeState.Loaded)?.overview?.devices?.singleOrNull {
            place is BridgePlace.Device && it.sidecar == place.id && it.thisDevice
        } ?: return
        if (model.place == place) {
            localPage = BridgeLocalPage(device.sidecar, active, viewModelScope) { active.requests.trySend(Unit) }.also { it.reload() }
        }
    }

    internal fun back(): Boolean {
        if (!model.back()) return false
        navigate(model.place)
        return true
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

    private fun retirePage() {
        closeName()
        localPage?.close()
        localPage = null
        endpointJob?.cancel()
        endpointJob = null
    }

    private fun retire() {
        retirePage()
        publishing.bind(null, locale)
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
            if (session !== current || !current.current()) {
                model.unavailable(current)
                return
            }
            publishing.bind(current, locale)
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
                val before = model.place
                if (!model.publish(current, snapshot)) break
                if (model.place != before) retirePage()
                signInPage?.let { if (!model.offersSignIn(current, it.target)) closeName() }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            model.publish(current, null)
        } finally {
            current.retire()
            if (session === current) {
                model.unavailable(current)
                closeName()
                localPage?.close()
                localPage = null
                publishing.bind(null, locale)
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
    val signIn: SidecarSignInBinding<Api>,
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
private class BridgeReadSession(val owner: BridgeOwner, private val hostRuns: () -> Boolean) : BridgePublishingSource, BridgeLocalSource, BridgeSignInSource {
    val requests = Channel<Unit>(Channel.CONFLATED).also { it.trySend(Unit) }

    @Volatile private var retired = false
    @Volatile private var enrollment: SidecarMemberEnrollment? = null

    private fun ownerCurrent(): Boolean = !retired && hostRuns() && owner.current()

    fun canContinue(): Boolean = ownerCurrent() && enrollment?.observationCurrent != false

    override fun current(): Boolean = ownerCurrent() && enrollment?.observationCurrent == true && ownerCurrent()

    override fun verified(): Boolean {
        if (current() && enrollment?.verifiedForRead() == true && current()) return true
        retire()
        return false
    }

    fun admit(enrollment: SidecarMemberEnrollment): Boolean {
        this.enrollment = enrollment
        return verified()
    }

    override fun listenToNames(notify: () -> Unit): () -> Unit {
        check(verified())
        val names = owner.sidecar.tlsSignIn()
        val listener = names.addListener(SidecarTlsSignInListener { notify() })
        try {
            names.refresh()
        } catch (failure: Exception) {
            listener.close()
            throw failure
        }
        return { listener.close() }
    }

    override fun readName(target: BridgeTarget): BridgeSignInState? {
        if (read()?.signInTarget(target) != true || !verified()) return null
        val json = owner.sidecar.tlsSignIn().state()
        return BridgeSignInState.read(target.entry, json)?.takeIf { verified() }
    }

    override fun saveName(request: BridgeSignInRequest): BridgeSignInResult {
        if (!verified()) return BridgeSignInResult.Lost
        val names = owner.sidecar.tlsSignIn()
        val attached = if (request.part == BridgeSignInPart.SIGN_IN && request.pays == "off") {
            // QD-1868. The SDK ends charges with Connected apps' network credential.
            // Only an explicit Off operation, including resuming a pending cutover, needs it.
            ConnectedAppsSession(owner.sidecar, owner.signIn, ::current)
        } else null
        try {
            if (attached != null && !attached.open(requireNotNull(enrollment), listen = false)) return BridgeSignInResult.Lost
            if (!verified()) return BridgeSignInResult.Lost
            return request.send(names::setSignIn, names::setRoutes, names::setInvites)
        } finally {
            attached?.close()
        }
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

    override fun disclosure(locale: String): BridgeDisclosure {
        owner.sidecar.setDisclosureLocale(locale)
        return bridgeDisclosure(owner.sidecar.disclosures(), locale)
    }

    override fun open(shown: BridgeDisclosure) {
        owner.sidecar.openDisclosureShown(shown.id, shown.version, shown.revision, shown.locale)
    }

    override fun acknowledge(shown: BridgeDisclosure) {
        owner.sidecar.ackDisclosureShown(shown.id, shown.version, shown.revision, shown.locale)
    }

    override fun subscribe(registration: BridgeRegistration, changed: () -> Unit, policyChanged: () -> Unit, reviewRequested: () -> Unit) {
        check(registration.current() && verified() && registration.current())
        val policy = requireNotNull(owner.sidecar.addDisclosuresListener { if (registration.current()) policyChanged() })
        registration.keep(AutoCloseable { policy.close() })
        check(registration.current() && verified() && registration.current())
        val live = requireNotNull(owner.sidecar.listeners().addListener(object : SidecarListenersListener {
            override fun onListenersChanged() { if (registration.current()) changed() }
            override fun onUiRequest(requestJson: String?) {
                if (registration.current() && bridgePublishRequest(requestJson)) reviewRequested()
            }
        }))
        registration.keep(AutoCloseable { live.close() })
    }

    override fun localDevice(id: String): BridgeLocalDevice? {
        if (!verified()) return null
        val localId = owner.sidecar.sidecarId?.idStr ?: return null
        if (id != localId || !verified()) return null
        val json = owner.sidecar.listeners().list("""{"include_own_view":true}""")
        return bridgeLocalDevice(json, localId, id).takeIf { verified() }
    }

    override fun change(action: BridgeLocalAction, currentPage: () -> Boolean) {
        val local = localDevice(action.id) ?: error("Device unavailable")
        val api = owner.sidecar.listeners()
        check(local.permits(action) && verified() && currentPage())
        when (action) {
            is BridgeLocalAction.Device -> api.hideDevice(action.hide)
            is BridgeLocalAction.HidePort -> api.hide(action.local.port.number.toLong(), action.local.port.proto, action.hide)
            is BridgeLocalAction.Label -> api.label(action.local.port.number.toLong(), action.local.port.proto, action.text, action.serviceType)
        }
    }

    override fun refresh() = owner.sidecar.listeners().refresh("")

    fun retire() {
        retired = true
        requests.close()
    }
}
