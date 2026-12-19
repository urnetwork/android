package com.bringyour.network.ui.bot.providers

import android.content.Context
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostEvent
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A new signed-in device or enrollment retires every old question, click and observation. */
internal class ProviderBinding(
    val current: () -> Boolean,
    val source: ProviderSource,
    val alerts: ProviderAlerts,
) {
    val changed = MutableStateFlow(0L)
}

internal class ProviderWindow(
    val owner: ProviderBinding,
    val focus: String?,
    val link: ProviderRoutes.Target? = null,
)

/**
 * One listener on the open app Sidecar. Only its verified identity generation
 * can wake a new read. Reading a page or acting never crosses a sign-in change.
 */
@Singleton
class ProviderInbox @Inject constructor(
    @ApplicationContext context: Context,
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "provider-questions") }.asCoroutineDispatcher()
    private val notifications = ProviderNotifications(context)
    private var started = false
    internal val owner = MutableStateFlow<ProviderBinding?>(null)
    internal val window = MutableStateFlow<ProviderWindow?>(null)

    internal fun start() {
        if (started) return
        started = true
        notifications.clear()
        scope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collectLatest { bind() }
        }
        scope.launch { host.events.collect { event -> receive(event) } }
    }

    private suspend fun bind() {
        if (owner.value?.current?.invoke() == true) return
        owner.value?.alerts?.close()
        owner.value = null
        window.value = null
        notifications.clear()
        if (!sidecarSurfaceRuns(host.state.value)) return
        val sidecar = access.sidecar.value ?: return
        val enrollment = withContext(worker) {
            runCatching { access.memberEnrollment(sidecar)?.takeIf { it.verifiedForRead() } }.getOrNull()
        } ?: return
        val current = {
            sidecarSurfaceRuns(host.state.value) && access.sidecar.value === sidecar && enrollment.observationCurrent
        }
        if (!current()) return
        val verified = { current() && enrollment.verifiedForRead() && current() }
        val observation = UUID.randomUUID().toString()
        val handle by lazy { sidecar.compute() }
        // can_answer is the only grant. A missing member in an old network
        // credential cannot prove that the network is personal.
        val source = ProviderController(
            observation = observation,
            personal = false,
            current = verified,
            providers = { handle.providers() },
            overruns = { cursor -> handle.overruns(cursor) },
            answerOverrun = { id, choice -> handle.answerOverrun(id, choice) },
        )
        owner.value = ProviderBinding(
            current, source, ProviderAlerts(enrollment.generation, observation, verified, source),
        )
    }

    private suspend fun receive(event: SidecarHostEvent) {
        if (event.kind != "compute_overrun") return
        val held = owner.value?.takeIf { it.current() } ?: return
        val alert = withContext(worker) { held.alerts.receive(event) } ?: return
        if (owner.value !== held || !held.current()) return
        notifications.post(alert)
        held.changed.value++
    }

    internal fun pages(held: ProviderBinding) = ProviderPages { read, show ->
        scope.launch {
            val next = withContext(worker) {
                if (held.current()) read() else ProviderPage.Unavailable
            }
            if (owner.value === held && held.current()) show(next)
        }
    }

    internal fun show(provider: String?) {
        val held = owner.value?.takeIf { it.current() } ?: return
        window.value = ProviderWindow(held, provider)
    }

    internal fun openNotification(id: String) {
        val held = owner.value?.takeIf { it.current() } ?: return
        val target = notifications.take(id) ?: return
        window.value = ProviderWindow(held, target.alert.notice.row.id, target)
    }

    internal fun dismiss(shown: ProviderWindow) {
        if (shown !== window.value) return
        window.value = null
        shown.owner.changed.value++
    }
}
