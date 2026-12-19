package com.bringyour.network.ui.account.connected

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
    internal val model = ConnectedAppsScreenModel(host.state.value, ::unavailableHost)

    private var visible = false
    private var session: ConnectedAppsSession? = null
    private var observer: Job? = null

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collect {
                    model.resetScroll()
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

    internal fun confirm(shown: ConnectedAppChange) {
        val current = session ?: return
        if (!visible || !current.current()) {
            bind()
            return
        }
        model.changes.submit(shown) { current.schedule(it) }
    }

    private fun bind() {
        session?.retire()
        observer?.cancel()
        observer = null
        session = null
        val currentHost = host.state.value
        val sidecar = access.sidecar.value
        model.replace(null, ConnectedAppsState.Host(currentHost))
        if (!visible || !sidecarSurfaceRuns(currentHost)) return
        if (sidecar == null) {
            model.replace(null, unavailableHost())
            return
        }
        val signIn = access.teamSignIn(sidecar)
        if (signIn?.current != true) {
            model.replace(null, ConnectedAppsState.Host(SidecarHostState.NotSignedIn))
            return
        }
        val next = ConnectedAppsSession(sidecar, signIn) {
            access.sidecar.value === sidecar && sidecarSurfaceRuns(host.state.value)
        }
        model.replace(next, ConnectedAppsState.Loading)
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
                model.publish(current, unavailableHost())
                return
            }
            for (signal in current.changed) {
                val change = current.takeChange()
                val (confirmed, read) = withContext(Dispatchers.IO) {
                    val confirmed = change != null && runCatching { current.apply(change) }.getOrDefault(false)
                    if (change != null && !confirmed) current.refresh()
                    confirmed to current.read()
                }
                if (!model.publish(current, read)) break
                if (change != null) model.changes.finish(change, confirmed)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            model.publish(current, ConnectedAppsState.Failed)
        } finally {
            if (session === current) session = null
            model.release(current)
            withContext(NonCancellable + Dispatchers.IO) { current.close() }
        }
    }

    private fun unavailableHost(): ConnectedAppsState.Host {
        val current = host.state.value
        if (!sidecarSurfaceRuns(current)) return ConnectedAppsState.Host(current)
        val sidecar = access.sidecar.value
        if (sidecar != null) {
            val signIn = access.teamSignIn(sidecar)
            val accountNotice = runCatching { signIn?.api()?.hasAccountSignInNotice() == true }.getOrDefault(false)
            if (signIn?.current != true || accountNotice) {
                return ConnectedAppsState.Host(SidecarHostState.NotSignedIn)
            }
        }
        return connectedAppsUnavailable
    }
}

/** The native controller belongs to the Sidecar. This lease owns only its API attachment and listener. */
internal class ConnectedAppsSession(
    val sidecar: Sidecar,
    private val signIn: SidecarSignInBinding<Api>,
    private val sameHost: () -> Boolean,
) : ConnectedAppsScope {
    val changed = Channel<Unit>(Channel.CONFLATED)
    private val refreshRequested = AtomicBoolean()
    private var apps: SidecarConnectedApps? = null
    private var scheduled: ConnectedAppChange? = null
    private var subscription: Sub? = null
    @Volatile private var enrollment: SidecarMemberEnrollment? = null

    @Volatile private var retired = false
    private val authorizedHost: Boolean get() = !retired && signIn.current && sameHost()

    // The worker checks the credential's member. At publication, recheck the same binding's
    // running generation and account sign-in notice before a queued reply can change the screen.
    override fun current(): Boolean = authorizedHost && enrollment?.current == true && authorizedHost

    private fun verified(): Boolean = authorizedHost && enrollment?.verifiedForRead() == true && authorizedHost

    fun open(enrollment: SidecarMemberEnrollment, listen: Boolean = true): Boolean {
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
            if (listen) {
                subscription = controller.addListener(SidecarConnectedAppsListener { changed.trySend(Unit) })
                changed.trySend(Unit)
            }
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

    // Schedule and take on the main thread. Use the same worker for reads and writes.
    fun schedule(change: ConnectedAppChange) {
        scheduled = change
        changed.trySend(Unit)
    }

    fun takeChange(): ConnectedAppChange? = scheduled.also { scheduled = null }

    fun apply(change: ConnectedAppChange): Boolean {
        val controller = apps ?: return false
        val memberId = enrollment?.expectedMemberId ?: return false
        val before = read()
        if (!verified() || !change.current(before, System.currentTimeMillis())) return false
        // No lock spans a network request. The SDK binds this exact member, controller
        // attachment and site snapshot through dispatch and suppresses stale replies.
        val confirmed = change.dispatch(memberId, controller::revokeForMember, controller::forgetForMember)
        return verified() && confirmed
    }

    fun read(): ConnectedAppsState {
        val controller = apps ?: return connectedAppsUnavailable
        val json = synchronized(owners) {
            if (owners[sidecar] !== this || !verified()) return connectedAppsUnavailable
            if (refreshRequested.getAndSet(false)) controller.refresh()
            val memberId = enrollment?.expectedMemberId ?: return connectedAppsUnavailable
            controller.stateForMember(memberId)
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
