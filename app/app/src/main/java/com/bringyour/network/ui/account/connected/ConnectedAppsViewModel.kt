package com.bringyour.network.ui.account.connected

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.SidecarSignInBinding
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarConnectedApps
import com.bringyour.sdk.SidecarConnectedAppsListener
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.IdentityHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class ConnectedAppsViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
) : ViewModel() {
    internal var state: ConnectedAppsState by mutableStateOf(ConnectedAppsState.Host(host.state.value))
        private set
    internal var scrollVersion by mutableStateOf(0L)
        private set

    private var visible = false
    private var session: ConnectedAppsSession? = null
    private var observer: Job? = null

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collect {
                    scrollVersion += 1
                    bind()
                }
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

    internal fun refresh() {
        if (!visible) return
        val current = session
        if (current == null) bind() else current.refresh()
    }

    private fun bind() {
        session?.retire()
        observer?.cancel()
        observer = null
        session = null
        val currentHost = host.state.value
        val sidecar = access.sidecar.value
        state = ConnectedAppsState.Host(currentHost)
        if (!visible || !sidecarSurfaceRuns(currentHost)) return
        if (sidecar == null) {
            state = unavailableHost()
            return
        }
        val signIn = access.teamSignIn(sidecar)
        if (signIn?.current != true) {
            state = ConnectedAppsState.Host(SidecarHostState.NotSignedIn)
            return
        }
        val next = ConnectedAppsSession(sidecar, signIn) {
            access.sidecar.value === sidecar && sidecarSurfaceRuns(host.state.value)
        }
        state = ConnectedAppsState.Loading
        session = next
        observer = viewModelScope.launch { observe(next) }
    }

    override fun onCleared() {
        hide()
    }

    private suspend fun observe(current: ConnectedAppsSession) {
        try {
            val admitted = withContext(Dispatchers.IO) {
                val enrollment = access.memberEnrollment(current.sidecar)
                enrollment != null && current.open(enrollment)
            }
            if (!admitted) {
                publish(current, unavailableHost())
                return
            }
            for (signal in current.changed) {
                val read = withContext(Dispatchers.IO) { current.read() }
                if (!publish(current, read)) break
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            publish(current, ConnectedAppsState.Failed)
        } finally {
            if (session === current) session = null
            withContext(NonCancellable + Dispatchers.IO) { current.close() }
        }
    }

    private fun publish(current: ConnectedAppsSession, read: ConnectedAppsState): Boolean {
        if (!visible || session !== current) return false
        if (!current.authorizedHost) {
            state = unavailableHost()
            return false
        }
        state = read
        return when (read) {
            is ConnectedAppsState.Host, ConnectedAppsState.WrongNetwork -> false
            else -> true
        }
    }

    private fun unavailableHost(): ConnectedAppsState.Host {
        val current = host.state.value
        val sidecar = access.sidecar.value
        return ConnectedAppsState.Host(when {
            !sidecarSurfaceRuns(current) -> current
            sidecar != null && access.teamSignIn(sidecar)?.current != true -> SidecarHostState.NotSignedIn
            else -> connectedAppsUnavailable.state
        })
    }
}

/** The native controller belongs to the Sidecar. This lease owns only its API attachment and listener. */
private class ConnectedAppsSession(
    val sidecar: Sidecar,
    private val signIn: SidecarSignInBinding<Api>,
    private val sameHost: () -> Boolean,
) {
    val changed = Channel<Unit>(Channel.CONFLATED)
    private val refreshRequested = AtomicBoolean()
    private var apps: SidecarConnectedApps? = null
    private var subscription: Sub? = null
    private var enrollment: SidecarMemberEnrollment? = null

    @Volatile private var retired = false
    val authorizedHost: Boolean get() = !retired && signIn.current && sameHost()

    private fun verified(): Boolean = authorizedHost && enrollment?.verifiedForRead() == true && authorizedHost

    fun open(enrollment: SidecarMemberEnrollment): Boolean {
        this.enrollment = enrollment
        if (!verified()) return false
        val api = signIn.api() ?: return false
        return synchronized(owners) {
            if (!verified()) return@synchronized false
            val controller = sidecar.connectedApps()
            if (!verified()) return@synchronized false
            apps = controller
            owners.put(sidecar, this)?.let { previous ->
                previous.retire()
                previous.changed.trySend(Unit)
            }
            // Force a fresh snapshot even if this sign-in reuses the same native API object.
            controller.setApi(null)
            controller.setApi(api)
            subscription = controller.addListener(SidecarConnectedAppsListener { changed.trySend(Unit) })
            changed.trySend(Unit)
            verified()
        }
    }

    fun refresh() {
        refreshRequested.set(true)
        changed.trySend(Unit)
    }

    fun retire() {
        retired = true
    }

    fun read(): ConnectedAppsState {
        val controller = apps ?: return connectedAppsUnavailable
        val json = synchronized(owners) {
            if (owners[sidecar] !== this || !verified()) return connectedAppsUnavailable
            if (refreshRequested.getAndSet(false)) controller.refresh()
            controller.state()
        }
        val decoded = decodeConnectedApps(json)
        return if (verified()) decoded else connectedAppsUnavailable
    }

    fun close() {
        changed.close()
        runCatching { subscription?.close() }
        synchronized(owners) {
            if (owners[sidecar] === this) {
                owners.remove(sidecar)
                runCatching { apps?.setApi(null) }
            }
        }
    }

    private companion object {
        val owners = IdentityHashMap<Sidecar, ConnectedAppsSession>()
    }
}
