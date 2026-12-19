package com.bringyour.network.ui.account.plans

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.executeOrDrop
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A6 and T61 share exactly one observed member on the current Sidecar. */
@HiltViewModel
class PlansViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
) : ViewModel() {
    internal val model = PlansScreenModel(post = { block -> viewModelScope.launch { block() } })
    val hostState: StateFlow<SidecarHostState> = host.state

    // Cancellation must run while a blocking browser return or code poll is waiting.
    private val workers = Executors.newCachedThreadPool()
    private val work: (() -> Unit) -> Unit = { workers.executeOrDrop(it) }
    private var controller: PlansController? = null
    private var current: () -> Boolean = { false }
    @Volatile private var binding = Any()
    private var visible = false
    internal var machines by mutableStateOf<GoogleMachineFlow?>(null)
        private set

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges, access.memberEnrollmentChanges) { _, _, _, _ -> Unit }
                .collectLatest { if (visible) bind() else if (!current()) clearBinding() }
        }
    }

    private suspend fun bind() {
        if (!visible || current()) return
        clearBinding()
        val ticket = binding
        if (!sidecarSurfaceRuns(host.state.value)) return
        val sidecar = access.sidecar.value ?: return
        val enrollment = withContext(Dispatchers.IO) {
            runCatching { access.memberEnrollment(sidecar)?.takeIf { it.verifiedForRead() } }.getOrNull()
        } ?: return
        val observed = {
            binding === ticket && sidecarSurfaceRuns(host.state.value) &&
                access.sidecar.value === sidecar && enrollment.observationCurrent
        }
        if (!visible || !observed()) return
        current = observed
        val flow = GoogleMachineFlow { read, show ->
            viewModelScope.launch {
                val next = withContext(Dispatchers.IO) { read() }
                if (observed()) show(next) else (next as? GooglePage.Relay)?.challenge?.retire()
            }
        }
        // No provider return address has been approved for this release.
        val route: PlanBrowserRoute? = null
        val source = SdkPlans(
            sidecar, { observed() && enrollment.verifiedForRead() && observed() },
            { context.resources.configuration.locales[0].toLanguageTag() }, route,
            {
                viewModelScope.launch {
                    if (visible && observed() && flow.page is GooglePage.Current) flow.reload()
                }
            }, work,
        )
        val phone = PhonePlansController(
            source, route?.scheme, System::currentTimeMillis, { checkNotNull(route).show(it) }, work,
        )
        controller = phone
        model.setTarget(phone)
        machines = flow
        flow.bind(SdkGooglePlans(source))
    }

    internal fun setVisible(next: Boolean) {
        visible = next
        model.setVisible(next)
        if (next) {
            if (!current()) retry() else if (machines?.page is GooglePage.Current) machines?.reload()
        }
    }

    internal fun retry() {
        if (current()) model.retry() else viewModelScope.launch { bind() }
    }

    internal fun held(flow: GoogleMachineFlow) = visible && machines === flow && current()

    internal fun clearBinding() {
        binding = Any()
        current = { false }
        machines?.bind(null)
        machines = null
        model.setTarget(null)
        controller?.close()
        controller = null
    }

    override fun onCleared() {
        clearBinding()
        model.close()
        workers.shutdown()
    }
}
