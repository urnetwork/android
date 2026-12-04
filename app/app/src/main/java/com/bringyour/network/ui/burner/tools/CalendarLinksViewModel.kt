package com.bringyour.network.ui.burner.tools

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.sidecar.SidecarSignInBinding
import com.bringyour.network.sidecar.sidecarSurfaceForgets
import com.bringyour.network.sidecar.sidecarSurfaceRuns
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sidecar
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

@HiltViewModel
class CalendarLinksViewModel @Inject constructor(
    private val host: SidecarHost,
    private val access: SidecarSdkAccess,
) : ViewModel() {
    internal val model = CalendarLinksScreenModel(post = { block -> viewModelScope.launch { block() } })
    private var controller: SdkCalendarLinksController? = null

    init {
        viewModelScope.launch {
            combine(host.state, access.sidecar, access.teamSignInChanges) { _, _, _ -> Unit }
                .collect { syncSource() }
        }
    }

    private fun syncSource() {
        val sidecar = access.sidecar.value
        controller = if (sidecar == null) null else {
            controller?.takeIf { it.sidecar === sidecar && it.current }
                ?: access.teamSignIn(sidecar)?.let { SdkCalendarLinksController(sidecar, it) }
        }
        model.setSource(host.state.value, controller)
    }

    private inner class SdkCalendarLinksController(
        val sidecar: Sidecar,
        private val signIn: SidecarSignInBinding<Api>,
    ) : CalendarLinksController {
        override val current: Boolean
            get() = access.sidecar.value === sidecar && signIn.current && !sidecarSurfaceForgets(host.state.value)

        override fun read(answer: (CalendarLinksRead) -> Unit) {
            viewModelScope.launch(Dispatchers.IO) {
                if (!current || !sidecarSurfaceRuns(host.state.value)) {
                    answer(CalendarLinksRead.Failed)
                    return@launch
                }
                val result = try {
                    decodeCalendarLinks(sidecar.calendar().links())
                } catch (_: Exception) {
                    CalendarLinksRead.Failed
                }
                answer(if (current && sidecarSurfaceRuns(host.state.value)) result else CalendarLinksRead.Failed)
            }
        }
    }
}
